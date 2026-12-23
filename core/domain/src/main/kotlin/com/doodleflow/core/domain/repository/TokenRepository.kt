package com.doodleflow.core.domain.repository

import com.doodleflow.core.domain.pricing.TokenPricing
import com.doodleflow.core.model.ReservationOutcome
import com.doodleflow.core.model.TokenBalance
import com.doodleflow.core.model.TokenTransaction
import kotlinx.coroutines.flow.Flow

/**
 * Token accounting. Spending is two-phase so an interrupted generation never costs anything: [reserveTokens]
 * holds the price, [commitReservation] makes it final once the drawing is saved, and [releaseReservation]
 * returns it otherwise. A committed spend is final; there is no refund operation.
 */
interface TokenRepository {
    fun observeBalance(): Flow<TokenBalance>
    fun observeTransactions(limit: Int): Flow<List<TokenTransaction>>

    /**
     * Holds [amount] under [referenceId], which must be unique per generation. Repeating the call with the same
     * reference never holds twice.
     */
    suspend fun reserveTokens(
        amount: Int,
        referenceId: String,
        ttlMillis: Long = TokenPricing.RESERVATION_TTL_MILLIS,
    ): ReservationOutcome

    /** True when the hold is committed afterwards (also when it already was). */
    suspend fun commitReservation(reservationId: String): Boolean

    /** True when the hold's tokens are not spent afterwards. A committed hold cannot be released. */
    suspend fun releaseReservation(reservationId: String): Boolean

    /**
     * Returns every hold left behind by a killed process. Only valid at startup, before anything can reserve:
     * it would also release live holds.
     */
    suspend fun releasePendingReservations(): Int
    suspend fun expireStaleReservations(nowMillis: Long): Int

    /** Credits the welcome tokens once per installation. */
    suspend fun grantInitialBalance(): Boolean
}
