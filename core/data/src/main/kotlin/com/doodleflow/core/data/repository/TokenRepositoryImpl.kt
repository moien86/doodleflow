package com.doodleflow.core.data.repository

import com.doodleflow.core.database.dao.BalanceRow
import com.doodleflow.core.database.dao.ReserveTxn
import com.doodleflow.core.database.dao.TokenDao
import com.doodleflow.core.database.mapper.toDomain
import com.doodleflow.core.data.support.TimeProvider
import com.doodleflow.core.domain.pricing.TokenPricing
import com.doodleflow.core.domain.repository.TokenRepository
import com.doodleflow.core.model.ReservationOutcome
import com.doodleflow.core.model.TokenBalance
import com.doodleflow.core.model.TokenReservation
import com.doodleflow.core.model.TokenTransaction
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Room-backed [TokenRepository]. All balance mutations are delegated to the atomic [TokenDao] transactions;
 * this class only maps entities to the sealed domain results and supplies wall-clock time. Because the
 * available balance is derived from the ledger, there is no counter to keep in sync and a partial write can
 * never leave the account in an inconsistent state — a reserve is fully applied or fully absent.
 *
 * The reservation lifecycle is real two-phase accounting: [reserveTokens] debits into a PENDING hold,
 * [commitReservation] finalises it, [releaseReservation] returns an uncommitted hold. Nothing here converts a
 * completed spend back into credit (no fake refund).
 */
@Singleton
class TokenRepositoryImpl @Inject constructor(
    private val dao: TokenDao,
    private val clock: TimeProvider,
) : TokenRepository {

    override fun observeBalance(): Flow<TokenBalance> = dao.observeBalance().map { it.toTokenBalance() }

    override suspend fun getBalance(): TokenBalance = dao.currentBalance().toTokenBalance()

    override suspend fun reserveTokens(
        amount: Int,
        referenceId: String,
        ttlMillis: Long,
    ): ReservationOutcome {
        require(amount > 0) { "cannot reserve a non-positive amount: $amount" }
        require(referenceId.isNotBlank()) { "a reservation needs a referenceId" }
        val now = clock.nowMillis()
        val expires = now + ttlMillis
        val txn = dao.reserve(referenceId, amount, now, expires)
        val existing = txn.reservation?.toDomain()
        return when (txn.status) {
            ReserveTxn.CREATED -> ReservationOutcome.Reserved(requireNotNull(existing))
            ReserveTxn.REPLAYED -> ReservationOutcome.Replayed(requireNotNull(existing))
            ReserveTxn.CONFLICT -> ReservationOutcome.Conflict(requireNotNull(existing), requested = amount)
            else -> ReservationOutcome.Insufficient(requested = amount, available = dao.currentBalance().available)
        }
    }

    override suspend fun commitReservation(reservationId: String): Boolean = dao.commit(reservationId)

    override suspend fun releaseReservation(reservationId: String): Boolean =
        dao.release(reservationId, clock.nowMillis())

    override suspend fun findReservationByReference(referenceId: String): TokenReservation? =
        dao.findReservationByReference(referenceId)?.toDomain()

    override suspend fun getReservation(reservationId: String): TokenReservation? =
        dao.findReservationById(reservationId)?.toDomain()

    override suspend fun getPendingReservations(): List<TokenReservation> =
        dao.findPendingReservations().map { it.toDomain() }

    override suspend fun releasePendingReservations(): Int = dao.releaseAllPending(clock.nowMillis())

    override suspend fun expireStaleReservations(nowMillis: Long): Int = dao.expireStale(nowMillis)

    override suspend fun grantInitialBalance(): Boolean = dao.grantIfAbsent(
        amount = TokenPricing.INITIAL_FREE_TOKENS,
        referenceId = TokenPricing.INITIAL_GRANT_REFERENCE,
        nowMillis = clock.nowMillis(),
    )

    override fun observeTransactions(limit: Int): Flow<List<TokenTransaction>> =
        dao.observeTransactions(limit).map { rows -> rows.map { it.toDomain() } }

    private fun BalanceRow.toTokenBalance(): TokenBalance = TokenBalance(available = available, reserved = reserved)
}
