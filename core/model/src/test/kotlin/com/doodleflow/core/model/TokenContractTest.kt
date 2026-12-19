package com.doodleflow.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TokenContractTest {

    private fun reservation(state: ReservationState, created: Long = 1_000L, expires: Long = 4_000L) =
        TokenReservation(
            id = "r1",
            referenceId = "run-1",
            amount = 7,
            state = state,
            createdAtMillis = created,
            expiresAtMillis = expires,
        )

    @Test
    fun ledgerSignIsFixedByType() {
        assertEquals(-7, TokenTransaction("t", "run-1", TokenTransactionType.RESERVE, -7, 1L).deltaAvailable)
        assertEquals(7, TokenTransaction("t", "run-1", TokenTransactionType.RELEASE, 7, 1L).deltaAvailable)
        assertFailsWith<IllegalArgumentException> {
            TokenTransaction("t", "run-1", TokenTransactionType.RESERVE, 7, 1L)
        }
        assertFailsWith<IllegalArgumentException> {
            TokenTransaction("t", "run-1", TokenTransactionType.RELEASE, -7, 1L)
        }
        assertFailsWith<IllegalArgumentException> {
            TokenTransaction("t", "run-1", TokenTransactionType.GRANT, 0, 1L)
        }
    }

    @Test
    fun aLedgerRowAlwaysCarriesItsExecutionReference() {
        assertFailsWith<IllegalArgumentException> {
            TokenTransaction("t", " ", TokenTransactionType.GRANT, 50, 1L)
        }
    }

    @Test
    fun onlyPendingHoldsAreStaleCheckable() {
        assertTrue(reservation(ReservationState.PENDING, expires = 2_000L).isStale(2_000L))
        assertFalse(reservation(ReservationState.PENDING).isStale(1_500L))
        assertFalse(reservation(ReservationState.COMMITTED, expires = 2_000L).isStale(9_000L))
        assertFalse(reservation(ReservationState.RELEASED, expires = 2_000L).isStale(9_000L))
    }

    @Test
    fun holdMustBePositiveAndBoundedInTime() {
        assertFailsWith<IllegalArgumentException> { reservation(ReservationState.PENDING).copy(amount = 0) }
        assertFailsWith<IllegalArgumentException> {
            reservation(ReservationState.PENDING, created = 5_000L, expires = 5_000L)
        }
    }

    @Test
    fun balanceNeverGoesNegativeAndGrossIsTheSum() {
        val balance = TokenBalance(available = 43, reserved = 7)
        assertEquals(50, balance.gross)
        assertFailsWith<IllegalArgumentException> { TokenBalance(available = -1) }
        assertFailsWith<IllegalArgumentException> { TokenBalance(available = 0, reserved = -1) }
    }
}
