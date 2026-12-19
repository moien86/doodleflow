package com.doodleflow.core.model

/**
 * Result of [com.doodleflow.core.domain.repository.TokenRepository.reserveTokens].
 * Modelled as a sealed type so a caller cannot forget the insufficient-balance case the way a bare
 * `Boolean` allowed, and so "already paid" is distinguishable from "cannot pay".
 */
sealed interface ReservationOutcome {
    /** A new hold was created; [TokenReservation.amount] was debited from the available balance. */
    data class Reserved(val reservation: TokenReservation) : ReservationOutcome

    /**
     * [reserveTokens] was called again with a `referenceId` that already exists AND the same amount, so
     * nothing was debited. The returned reservation is the original one, in whatever state it reached:
     * - PENDING: still held. The caller owns a valid entitlement and may start the run.
     * - COMMITTED: an earlier run of this reference already finished and was charged. Re-running it under
     *   the same reference is a fresh execution with no payment behind it, so it must be refused.
     * - RELEASED or EXPIRED: the hold was returned; the caller must reserve under a NEW reference.
     */
    data class Replayed(val reservation: TokenReservation) : ReservationOutcome

    /**
     * The `referenceId` already exists but was reserved for a different amount, which means the caller's
     * view of the price is stale (complexity changed between attempts). No tokens moved and the caller
     * must not start the run. The repository never adjusts a hold, and never charges the difference.
     */
    data class Conflict(
        val reservation: TokenReservation,
        val requested: Int,
    ) : ReservationOutcome

    /** Not enough available balance. No row was written and no tokens moved. */
    data class Insufficient(val requested: Int, val available: Int) : ReservationOutcome
}
