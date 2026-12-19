package com.doodleflow.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.doodleflow.core.database.entity.TokenLedgerEntity
import com.doodleflow.core.database.entity.TokenReservationEntity
import kotlinx.coroutines.flow.Flow

/**
 * Token ledger + reservation access. The available balance is *derived* as `SUM(delta_available)` over the
 * ledger (no separate balance row), and `reserved` as `SUM(amount)` over PENDING holds. Every state change
 * is a single [Transaction] method so a read-check-write can never interleave with another writer: Room
 * serialises these through the database connection, which is exactly what "reserve is atomic / no double
 * charge / no double refund" requires. The concrete logic lives here rather than in the repository because
 * atomicity must span several statements.
 */
@Dao
abstract class TokenDao {
    @Query(
        "SELECT (SELECT COALESCE(SUM(delta_available), 0) FROM token_ledger) AS available, " +
            "(SELECT COALESCE(SUM(amount), 0) FROM token_reservations WHERE state = 'PENDING') AS reserved",
    )
    abstract fun observeBalance(): Flow<BalanceRow>

    @Query(
        "SELECT (SELECT COALESCE(SUM(delta_available), 0) FROM token_ledger) AS available, " +
            "(SELECT COALESCE(SUM(amount), 0) FROM token_reservations WHERE state = 'PENDING') AS reserved",
    )
    abstract suspend fun currentBalance(): BalanceRow

    @Query("SELECT * FROM token_ledger ORDER BY timestamp_millis DESC, id DESC LIMIT :limit")
    abstract fun observeTransactions(limit: Int): Flow<List<TokenLedgerEntity>>

    @Query("SELECT * FROM token_ledger WHERE reference_id = :referenceId AND type = :type")
    abstract suspend fun findLedgerByReferenceAndType(referenceId: String, type: String): List<TokenLedgerEntity>

    @Query("SELECT * FROM token_reservations WHERE reference_id = :referenceId")
    abstract suspend fun findReservationByReference(referenceId: String): TokenReservationEntity?

    @Query("SELECT * FROM token_reservations WHERE id = :reservationId")
    abstract suspend fun findReservationById(reservationId: String): TokenReservationEntity?

    @Query("SELECT * FROM token_reservations WHERE state = 'PENDING' AND expires_at_millis <= :nowMillis")
    abstract suspend fun findStalePending(nowMillis: Long): List<TokenReservationEntity>

    @Query("SELECT * FROM token_reservations WHERE state = 'PENDING'")
    abstract suspend fun findPendingReservations(): List<TokenReservationEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertReservationIgnore(reservation: TokenReservationEntity): Long

    @Insert
    abstract suspend fun insertLedger(entry: TokenLedgerEntity)

    /** Guarded transition: only flips when the row is still in [expectedState]; returns rows changed (0/1). */
    @Query("UPDATE token_reservations SET state = :newState WHERE id = :id AND state = :expectedState")
    abstract suspend fun transitionState(id: String, expectedState: String, newState: String): Int

    /**
     * Idempotent, atomic debit. Replays a known [referenceId] without moving tokens; otherwise reserves only
     * when the derived available balance covers [amount], writing the reservation row and its RESERVE ledger
     * row in one transaction. Never lets the balance go negative.
     */
    @Transaction
    open suspend fun reserve(
        referenceId: String,
        amount: Int,
        createdAtMillis: Long,
        expiresAtMillis: Long,
    ): ReserveTxn {
        findReservationByReference(referenceId)?.let { return replayOutcome(it, amount) }
        if (currentBalance().available < amount) return ReserveTxn(ReserveTxn.INSUFFICIENT, null)
        val reservation = TokenReservationEntity(
            id = referenceId,
            referenceId = referenceId,
            amount = amount,
            state = TokenReservationEntity.STATE_PENDING,
            createdAtMillis = createdAtMillis,
            expiresAtMillis = expiresAtMillis,
        )
        val inserted = insertReservationIgnore(reservation)
        if (inserted == -1L) {
            val raced = findReservationByReference(referenceId)
                ?: return ReserveTxn(ReserveTxn.INSUFFICIENT, null)
            return replayOutcome(raced, amount)
        }
        insertLedger(
            TokenLedgerEntity(
                id = "$referenceId:reserve",
                referenceId = referenceId,
                type = TokenLedgerEntity.TYPE_RESERVE,
                deltaAvailable = -amount,
                timestampMillis = createdAtMillis,
            ),
        )
        return ReserveTxn(ReserveTxn.CREATED, reservation)
    }

    /** A known reference never moves tokens: same amount replays, a different amount is a price conflict. */
    private fun replayOutcome(existing: TokenReservationEntity, amount: Int): ReserveTxn =
        if (existing.amount == amount) ReserveTxn(ReserveTxn.REPLAYED, existing)
        else ReserveTxn(ReserveTxn.CONFLICT, existing)

    /**
     * Finalises a PENDING hold. Already-COMMITTED returns true (no-op); committing a released/expired hold
     * returns false. No ledger row is written: the RESERVE debit already happened, so commit only stops the
     * hold counting as reserved.
     */
    @Transaction
    open suspend fun commit(reservationId: String): Boolean {
        val current = findReservationById(reservationId) ?: return false
        if (current.state == TokenReservationEntity.STATE_COMMITTED) return true
        if (current.state != TokenReservationEntity.STATE_PENDING) return false
        transitionState(
            reservationId,
            TokenReservationEntity.STATE_PENDING,
            TokenReservationEntity.STATE_COMMITTED,
        )
        return findReservationById(reservationId)?.state == TokenReservationEntity.STATE_COMMITTED
    }

    /**
     * Returns a PENDING hold's tokens. A COMMITTED hold can never be refunded (returns false). The state flip
     * and its single RELEASE credit are guarded so a hold is returned at most once even under a race.
     */
    @Transaction
    open suspend fun release(reservationId: String, nowMillis: Long): Boolean {
        val current = findReservationById(reservationId) ?: return false
        if (current.state == TokenReservationEntity.STATE_PENDING) {
            val changed = transitionState(
                reservationId,
                TokenReservationEntity.STATE_PENDING,
                TokenReservationEntity.STATE_RELEASED,
            )
            if (changed == 1) {
                insertLedger(
                    TokenLedgerEntity(
                        id = "$reservationId:release",
                        referenceId = current.referenceId,
                        type = TokenLedgerEntity.TYPE_RELEASE,
                        deltaAvailable = current.amount,
                        timestampMillis = nowMillis,
                    ),
                )
            }
        }
        val after = findReservationById(reservationId)?.state
        return after == TokenReservationEntity.STATE_RELEASED || after == TokenReservationEntity.STATE_EXPIRED
    }

    /** Sweeps expired PENDING holds: transitions to EXPIRED and writes one RELEASE credit each. Returns count. */
    @Transaction
    open suspend fun expireStale(nowMillis: Long): Int {
        var swept = 0
        for (stale in findStalePending(nowMillis)) {
            val changed = transitionState(
                stale.id,
                TokenReservationEntity.STATE_PENDING,
                TokenReservationEntity.STATE_EXPIRED,
            )
            if (changed == 1) {
                insertLedger(
                    TokenLedgerEntity(
                        id = "${stale.id}:release",
                        referenceId = stale.referenceId,
                        type = TokenLedgerEntity.TYPE_RELEASE,
                        deltaAvailable = stale.amount,
                        timestampMillis = nowMillis,
                    ),
                )
                swept++
            }
        }
        return swept
    }

    /**
     * Releases *every* PENDING hold regardless of expiry — the application-start recovery sweep. At start no
     * run can be in flight, so each returned credit cancels a dead process's hold (a release, not a refund).
     * Returns how many holds were released.
     */
    @Transaction
    open suspend fun releaseAllPending(nowMillis: Long): Int {
        var released = 0
        for (pending in findPendingReservations()) {
            val changed = transitionState(
                pending.id,
                TokenReservationEntity.STATE_PENDING,
                TokenReservationEntity.STATE_RELEASED,
            )
            if (changed == 1) {
                insertLedger(
                    TokenLedgerEntity(
                        id = "${pending.id}:release",
                        referenceId = pending.referenceId,
                        type = TokenLedgerEntity.TYPE_RELEASE,
                        deltaAvailable = pending.amount,
                        timestampMillis = nowMillis,
                    ),
                )
                released++
            }
        }
        return released
    }

    /** Writes the initial GRANT at most once per [referenceId]; returns false when already granted. */
    @Transaction
    open suspend fun grantIfAbsent(amount: Int, referenceId: String, nowMillis: Long): Boolean {
        if (findLedgerByReferenceAndType(referenceId, TokenLedgerEntity.TYPE_GRANT).isNotEmpty()) return false
        insertLedger(
            TokenLedgerEntity(
                id = referenceId,
                referenceId = referenceId,
                type = TokenLedgerEntity.TYPE_GRANT,
                deltaAvailable = amount,
                timestampMillis = nowMillis,
            ),
        )
        return true
    }
}

/** Aggregate balance projection; the query aliases must match these constructor parameter names exactly. */
data class BalanceRow(val available: Int, val reserved: Int)

/** Outcome of a reserve attempt; the repository maps [status] into the sealed ReservationOutcome. */
class ReserveTxn(val status: Int, val reservation: TokenReservationEntity?) {
    companion object {
        const val INSUFFICIENT = 0
        const val CREATED = 1
        const val REPLAYED = 2
        const val CONFLICT = 3
    }
}
