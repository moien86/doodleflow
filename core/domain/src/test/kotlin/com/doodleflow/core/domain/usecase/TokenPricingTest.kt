package com.doodleflow.core.domain.usecase

import com.doodleflow.core.domain.pricing.TokenPricing
import com.doodleflow.core.domain.usecase.tokens.CanAffordUseCase
import com.doodleflow.core.domain.usecase.tokens.*
import com.doodleflow.core.model.ReservationOutcome
import com.doodleflow.core.model.ReservationState
import kotlin.test.assertIs
import kotlin.coroutines.cancellation.CancellationException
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
        val consume = ReserveTokensUseCase(repo)
        assertIs<ReservationOutcome.Insufficient>(consume(DrawingComplexity.MEDIUM, "project#attempt-1"))
        assertEquals(5, repo.balance.value.available)
        assertEquals(0, repo.balance.value.reserved)
    }

    @Test
    fun sameReferenceNeverChargesTwice() = runTest {
        val repo = FakeTokenRepository(initial = 50)
        val consume = ReserveTokensUseCase(repo)
        assertIs<ReservationOutcome.Reserved>(consume(7, "project#attempt-1"))
        assertIs<ReservationOutcome.Replayed>(consume(7, "project#attempt-1"))
        assertEquals(43, repo.balance.value.available)
        assertEquals(7, repo.balance.value.reserved)
        assertEquals(0, repo.broadSweeps)
    }

    @Test
    fun blankReferenceAndNonPositiveAmountAreRejected() = runTest {
        val consume = ReserveTokensUseCase(FakeTokenRepository())
        assertFailsWith<IllegalArgumentException> { consume(0, "op") }
        assertFailsWith<IllegalArgumentException> { consume(7, " ") }
        assertFailsWith<IllegalArgumentException> { consume(7, "p#a", 0) }
        assertFailsWith<IllegalArgumentException> { CommitReservationUseCase(FakeTokenRepository())(" ") }
        assertFailsWith<IllegalArgumentException> { ReleaseReservationUseCase(FakeTokenRepository())("") }
    }

    @Test fun conflictDoesNotResizeOrMoveTokens() = runTest {
        val repo = FakeTokenRepository()
        val reserve = ReserveTokensUseCase(repo)
        reserve(7, "p#a")
        val conflict = assertIs<ReservationOutcome.Conflict>(reserve(15, "p#a"))
        assertEquals(7, conflict.reservation.amount)
        assertEquals(15, conflict.requested)
        assertEquals(TokenBalance(43, 7), repo.balance.value)
    }

    @Test fun commitAndReleasePreserveRepositoryOutcomesAndTerminalReplays() = runTest {
        val repo = FakeTokenRepository()
        val reserve = ReserveTokensUseCase(repo)
        val hold = assertIs<ReservationOutcome.Reserved>(reserve(7, "p#a")).reservation
        val commit = CommitReservationUseCase(repo); val release = ReleaseReservationUseCase(repo)
        assertTrue(commit(hold.id)); assertTrue(commit(hold.id)); assertFalse(release(hold.id))
        assertEquals(ReservationState.COMMITTED, assertIs<ReservationOutcome.Replayed>(reserve(7, "p#a")).reservation.state)
        val other = assertIs<ReservationOutcome.Reserved>(reserve(3, "p#b")).reservation
        assertTrue(release(other.id)); assertTrue(release(other.id)); assertFalse(commit(other.id))
        assertEquals(ReservationState.RELEASED, assertIs<ReservationOutcome.Replayed>(reserve(3, "p#b")).reservation.state)
        assertFalse(commit("unknown")); assertFalse(release("unknown"))
        assertEquals(TokenBalance(43, 0), repo.balance.value)
    }

    @Test fun recoveryIsExplicitAndStaleOnlyDoesNotReleaseLiveHolds() = runTest {
        val repo = FakeTokenRepository(); val reserve = ReserveTokensUseCase(repo)
        reserve(3, "p#stale", 10); reserve(7, "p#live", 100)
        assertEquals(0, repo.broadSweeps); assertEquals(0, repo.staleSweeps)
        assertEquals(1, ExpireStaleReservationsUseCase(repo)(10))
        assertEquals(ReservationState.EXPIRED, assertIs<ReservationOutcome.Replayed>(reserve(3, "p#stale", 10)).reservation.state)
        assertEquals(TokenBalance(43, 7), repo.balance.value)
        assertEquals(1, AbandonInterruptedReservationsUseCase(repo)())
        assertEquals(TokenBalance(50, 0), repo.balance.value)
    }

    @Test fun cancellationAndUnexpectedRepositoryErrorsAreNotWrapped() = runTest {
        val repo = FakeTokenRepository()
        val cancellation = CancellationException("cancelled")
        repo.beforeReserve = { throw cancellation }
        assertTrue(assertFailsWith<CancellationException> { ReserveTokensUseCase(repo)(7, "p#a") } === cancellation)
        val failure = IllegalStateException("database")
        repo.beforeReserve = { throw failure }
        assertTrue(assertFailsWith<IllegalStateException> { ReserveTokensUseCase(repo)(7, "p#a") } === failure)
        assertEquals(TokenBalance(50), repo.balance.value)
    }

    @Test fun settlementAndRecoveryWrappersPreserveCancellation() = runTest {
        val failure = CancellationException("interrupted")
        val repo = object : com.doodleflow.core.domain.repository.TokenRepository by FakeTokenRepository() {
            override suspend fun commitReservation(reservationId: String): Boolean = throw failure
            override suspend fun releaseReservation(reservationId: String): Boolean = throw failure
            override suspend fun releasePendingReservations(): Int = throw failure
            override suspend fun expireStaleReservations(nowMillis: Long): Int = throw failure
        }
        assertTrue(assertFailsWith<CancellationException> { CommitReservationUseCase(repo)("hold") } === failure)
        assertTrue(assertFailsWith<CancellationException> { ReleaseReservationUseCase(repo)("hold") } === failure)
        assertTrue(assertFailsWith<CancellationException> { AbandonInterruptedReservationsUseCase(repo)() } === failure)
        assertTrue(assertFailsWith<CancellationException> { ExpireStaleReservationsUseCase(repo)(10) } === failure)
    }
}
