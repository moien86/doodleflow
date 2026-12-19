package com.doodleflow.core.domain.usecase.tokens

import com.doodleflow.core.domain.pricing.TokenPricing
import com.doodleflow.core.domain.repository.TokenRepository
import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.TokenBalance
import com.doodleflow.core.model.ReservationOutcome
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged

/** Observes the current token balance. */
class ObserveTokenBalanceUseCase(private val repository: TokenRepository) {
    operator fun invoke(): Flow<TokenBalance> = repository.observeBalance().distinctUntilChanged()
}

/** Estimates the token cost of a drawing. Always delegates to [TokenPricing]. */
class EstimateTokenCostUseCase {
    operator fun invoke(complexity: DrawingComplexity): Int = TokenPricing.costFor(complexity)
}

/**
 * Checks whether [balance] covers [cost]. The UI uses this for display only;
 * the authoritative check is the atomic one inside [TokenRepository.reserveTokens].
 */
class CanAffordUseCase {
    operator fun invoke(balance: TokenBalance, cost: Int): Boolean = cost >= 0 && balance.available >= cost
}

/**
 * Thin accounting wrapper, NOT an execution coordinator. The caller must already have persisted
 * the attempt association. A PENDING replay alone does not prove an engine run is unstarted.
 * No recovery sweep or engine start is performed here.
 */
class ReserveTokensUseCase(private val repository: TokenRepository) {
    suspend operator fun invoke(
        amount: Int,
        referenceId: String,
        ttlMillis: Long = TokenPricing.RESERVATION_TTL_MILLIS,
    ): ReservationOutcome {
        require(amount > 0) { "Token amount must be positive" }
        require(referenceId.isNotBlank()) { "Execution attempt reference must not be blank" }
        require(ttlMillis > 0) { "Reservation TTL must be positive" }
        currentCoroutineContext().ensureActive()
        return repository.reserveTokens(amount, referenceId, ttlMillis)
    }

    suspend operator fun invoke(complexity: DrawingComplexity, referenceId: String): ReservationOutcome =
        invoke(TokenPricing.costFor(complexity), referenceId)
}

/** Call only for a COMPLETED run whose reservation ownership is proven. */
class CommitReservationUseCase(private val repository: TokenRepository) {
    suspend operator fun invoke(reservationId: String): Boolean {
        require(reservationId.isNotBlank()) { "Reservation id must not be blank" }
        currentCoroutineContext().ensureActive()
        return repository.commitReservation(reservationId)
    }
}

/** Never release a hold belonging to an ambiguously active/global engine run. */
class ReleaseReservationUseCase(private val repository: TokenRepository) {
    suspend operator fun invoke(reservationId: String): Boolean {
        require(reservationId.isNotBlank()) { "Reservation id must not be blank" }
        currentCoroutineContext().ensureActive()
        return repository.releaseReservation(reservationId)
    }
}

/** Startup-only, before ANY run. The :app startup owner must explicitly invoke this once. */
class AbandonInterruptedReservationsUseCase(private val repository: TokenRepository) {
    suspend operator fun invoke(): Int {
        currentCoroutineContext().ensureActive()
        return repository.releasePendingReservations()
    }
}

/** Explicit stale-only sweep; never implicitly invoked by a VM or by reserve. */
class ExpireStaleReservationsUseCase(private val repository: TokenRepository) {
    suspend operator fun invoke(nowMillis: Long): Int {
        require(nowMillis >= 0) { "Expiry time must not be negative" }
        currentCoroutineContext().ensureActive()
        return repository.expireStaleReservations(nowMillis)
    }
}
