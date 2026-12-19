package com.doodleflow.core.domain.repository

import com.doodleflow.core.domain.pricing.TokenPricing
import com.doodleflow.core.model.ReservationOutcome
import com.doodleflow.core.model.TokenBalance
import com.doodleflow.core.model.TokenReservation
import com.doodleflow.core.model.ReservationState
import com.doodleflow.core.model.TokenTransaction
import kotlinx.coroutines.flow.Flow

/**
 * Token accounting behind a two-phase reservation lifecycle, so a run that dies mid-way can neither
 * silently charge nor silently strand tokens.
 *
 * Reserve debits the available balance into a hold. [commitReservation] makes it a final spend.
 * [releaseReservation] hands an uncommitted hold back. There is no refund path: a committed spend is
 * final, and the only credit-raising operations are GRANT, TOP_UP and releasing an outstanding hold.
 *
 * Implementation lives in `:core:data` (Dev 4). Callers are `:core:domain` use cases (Dev 3); ViewModels
 * must not call this repository directly. All functions are safe to call from the main thread.
 *
 * ## Guarantees Dev 4 must provide
 * - **Atomic.** A reserve debits the balance and writes its ledger row plus reservation row in one
 *   database transaction. Never "read balance, check, write balance" across suspension points.
 * - **Idempotent per referenceId.** `referenceId` is unique across reservations (enforced by a UNIQUE
 *   index). Replaying a reserve moves no tokens; a differing amount is a [ReservationOutcome.Conflict],
 *   never a top-up of the difference.
 * - **No double charging.** Commit only transitions PENDING. Committing an already-COMMITTED id returns
 *   true; committing a RELEASED or EXPIRED id returns false rather than charging again.
 * - **No fake refunds.** Release can only return what a PENDING hold still has, capped at that amount.
 * - **Derivable balance.** `available == sum(TokenTransaction.deltaAvailable)` at all times.
 */
interface TokenRepository {
    /** Emits the current balance on collection and on every change. Never completes. */
    fun observeBalance(): Flow<TokenBalance>

    suspend fun getBalance(): TokenBalance

    /**
     * Debits [amount] from the available balance into a hold identified by [referenceId].
     *
     * [referenceId] is the durable execution reference: it must be reproducible after process death, so
     * the caller generates it once, persists it with the project before starting the run, and reuses it
     * for that run's whole life. See the settlement matrix in `docs/CONTRACT_CHECKPOINT.md`.
     *
     * Returns [ReservationOutcome.Insufficient] without writing anything when the available balance is
     * too low, and [ReservationOutcome.Conflict] when the reference exists with a different amount.
     */
    suspend fun reserveTokens(
        amount: Int,
        referenceId: String,
        ttlMillis: Long = TokenPricing.RESERVATION_TTL_MILLIS,
    ): ReservationOutcome

    /**
     * Makes a PENDING hold final. True when the hold is COMMITTED afterwards; false for an unknown,
     * RELEASED or EXPIRED id.
     * The only correct call site is after the engine reports
     * [com.doodleflow.core.model.DrawingProgress.State.COMPLETED].
     */
    suspend fun commitReservation(reservationId: String): Boolean

    /**
     * Returns a hold's tokens to the available balance.
     * True when the hold's tokens are not spent afterwards (PENDING released, or already RELEASED/EXPIRED);
     * false for an unknown or COMMITTED id. Call on every non-completed end: STOPPED, CANCELLED, FAILED.
     */
    suspend fun releaseReservation(reservationId: String): Boolean

    suspend fun findReservationByReference(referenceId: String): TokenReservation?

    suspend fun getReservation(reservationId: String): TokenReservation?

    /** Every hold currently in [ReservationState.PENDING]. */
    suspend fun getPendingReservations(): List<TokenReservation>

    /**
     * Releases every PENDING hold and returns how many were released.
     *
     * This is the process-death recovery sweep, and the answer to "which side owns expiry":
     * the *rule* is owned by `TokenPricing.RESERVATION_TTL_MILLIS` (Architect), the *storage and the
     * transition* by this repository (Dev 4), and the *invocation* by the token coordinator use case
     * (Dev 3), which must call it once at application start and again before every reserve.
     *
     * At application start no run can be in flight, so every PENDING hold found then belongs to a dead
     * process and returning its tokens is a release, not a refund.
     */
    suspend fun releasePendingReservations(): Int

    /**
     * Releases PENDING holds whose `expiresAtMillis` has passed, for a run that hung without ever
     * finishing in a live process. Returns the number released. [releasePendingReservations] is the
     * broader sweep; this one is time-bounded.
     */
    suspend fun expireStaleReservations(nowMillis: Long): Int

    /** Credits [TokenPricing.INITIAL_FREE_TOKENS] exactly once, idempotent by reference. */
    suspend fun grantInitialBalance(): Boolean

    /** Ledger rows, newest first. */
    fun observeTransactions(limit: Int): Flow<List<TokenTransaction>>
}
