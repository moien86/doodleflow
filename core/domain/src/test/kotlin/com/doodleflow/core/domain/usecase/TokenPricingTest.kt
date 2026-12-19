package com.doodleflow.core.domain.usecase

import com.doodleflow.core.domain.pricing.TokenPricing
import com.doodleflow.core.domain.usecase.tokens.CanAffordUseCase
import com.doodleflow.core.domain.usecase.tokens.ConsumeTokensUseCase
import com.doodleflow.core.domain.usecase.tokens.EstimateTokenCostUseCase
import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.TokenBalance
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TokenPricingTest {
    @Test
    fun exactCostsArePreserved() {
        assertEquals(3, TokenPricing.costFor(DrawingComplexity.SIMPLE))
        assertEquals(7, TokenPricing.costFor(DrawingComplexity.MEDIUM))
        assertEquals(15, TokenPricing.costFor(DrawingComplexity.DETAILED))
        assertEquals(25, TokenPricing.costFor(DrawingComplexity.HIGH_DETAIL))
        assertEquals(50, TokenPricing.INITIAL_FREE_TOKENS)
    }

    @Test
    fun estimateDelegatesToTokenPricing() {
        val estimate = EstimateTokenCostUseCase()
        for (c in DrawingComplexity.values()) assertEquals(TokenPricing.costFor(c), estimate(c))
    }

    @Test
    fun affordability() {
        val canAfford = CanAffordUseCase()
        assertTrue(canAfford(TokenBalance(3), 3))
        assertFalse(canAfford(TokenBalance(2), 3))
    }

    @Test
    fun insufficientBalanceReturnsFalseAndChargesNothing() = runTest {
        val repo = FakeTokenRepository(initial = 5)
        val consume = ConsumeTokensUseCase(repo)
        assertFalse(consume(DrawingComplexity.MEDIUM, "ref-1"))
        assertEquals(5, repo.balance.value.available)
        assertTrue(repo.charges.isEmpty())
    }

    @Test
    fun sameReferenceNeverChargesTwice() = runTest {
        val repo = FakeTokenRepository(initial = 50)
        val consume = ConsumeTokensUseCase(repo)
        assertTrue(consume(7, "op-1"))
        assertTrue(consume(7, "op-1"))
        assertEquals(43, repo.balance.value.available)
        assertEquals(listOf(7 to "op-1"), repo.charges)
    }

    @Test
    fun blankReferenceAndNonPositiveAmountAreRejected() = runTest {
        val consume = ConsumeTokensUseCase(FakeTokenRepository())
        assertFailsWith<IllegalArgumentException> { consume(0, "op") }
        assertFailsWith<IllegalArgumentException> { consume(7, " ") }
    }
}
