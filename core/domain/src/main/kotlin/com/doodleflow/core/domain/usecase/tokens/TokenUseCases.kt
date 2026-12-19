package com.doodleflow.core.domain.usecase.tokens

import com.doodleflow.core.domain.pricing.TokenPricing
import com.doodleflow.core.domain.repository.TokenRepository
import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.TokenBalance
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
 * the authoritative check is the atomic one inside [TokenRepository.consumeTokens].
 */
class CanAffordUseCase {
    operator fun invoke(balance: TokenBalance, cost: Int): Boolean = cost >= 0 && balance.available >= cost
}

/**
 * Charges tokens for one operation. Idempotency and atomicity are the repository's contract
 * (`consumeTokens` is idempotent per `referenceId` and atomic with the balance check).
 * This use case enforces that a positive amount and a non-blank, stable reference id are
 * always supplied, so a charge can never be issued without one.
 *
 * Returns `true` when the tokens were consumed (or were already consumed for this reference),
 * `false` when the balance is insufficient.
 */
class ConsumeTokensUseCase(private val repository: TokenRepository) {
    suspend operator fun invoke(amount: Int, referenceId: String): Boolean {
        require(amount > 0) { "Token amount must be positive" }
        require(referenceId.isNotBlank()) { "Token operation referenceId must not be blank" }
        return repository.consumeTokens(amount, referenceId)
    }

    suspend operator fun invoke(complexity: DrawingComplexity, referenceId: String): Boolean =
        invoke(TokenPricing.costFor(complexity), referenceId)
}
