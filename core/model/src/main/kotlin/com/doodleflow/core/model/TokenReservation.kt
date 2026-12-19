package com.doodleflow.core.model

/**
 * Lifecycle of a token hold.
 * [PENDING] holds tokens out of [TokenBalance.available]; [COMMITTED] is a final spend;
 * [RELEASED] returned them; [EXPIRED] is a sweep of a PENDING hold whose run died without finishing.
 * COMMITTED, RELEASED and EXPIRED are terminal.
 */
enum class ReservationState { PENDING, COMMITTED, RELEASED, EXPIRED }

/**
 * A hold against the balance, created by `TokenRepository.reserveTokens`.
 * [referenceId] is unique across all reservations (the execution-attempt id, never the bare project id) and is what
 * makes reserving idempotent: a replay with the same reference returns the existing reservation
 * instead of debiting twice.
 * [expiresAtMillis] bounds how long a crashed run can strand tokens; the sweep only ever RELEASEs,
 * it never invents credit.
 */
data class TokenReservation(
    val id: String,
    val referenceId: String,
    val amount: Int,
    val state: ReservationState,
    val createdAtMillis: Long,
    val expiresAtMillis: Long,
) {
    init {
        require(id.isNotBlank()) { "reservation id must not be blank" }
        require(referenceId.isNotBlank()) { "reservation referenceId must not be blank" }
        require(amount > 0) { "a reservation must hold a positive amount, got $amount" }
        require(expiresAtMillis > createdAtMillis) {
            "expiresAtMillis ($expiresAtMillis) must be after createdAtMillis ($createdAtMillis)"
        }
    }

    fun isStale(nowMillis: Long): Boolean = state == ReservationState.PENDING && nowMillis >= expiresAtMillis
}
