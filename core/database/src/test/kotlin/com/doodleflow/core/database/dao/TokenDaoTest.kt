package com.doodleflow.core.database.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.doodleflow.core.database.DoodleFlowDatabase
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Exercises the reservation lifecycle against a real (in-memory) Room database via Robolectric, so the
 * `@Transaction` atomicity, idempotency, and state-guard behaviour is tested for real rather than mocked.
 *
 * Cannot execute in this workspace: there is no Android SDK and `dl.google.com` is unreachable, so the Room
 * KSP-generated DAO implementations are never produced. These are the tests that require a full Android build
 * environment (see the build status in the final report).
 */
@RunWith(RobolectricTestRunner::class)
class TokenDaoTest {
    private lateinit var db: DoodleFlowDatabase
    private lateinit var dao: TokenDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, DoodleFlowDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.tokenDao()
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun grantInitialBalance_isIdempotentAndCreditsOnce() = runTest {
        assertThat(dao.grantIfAbsent(50, "initial-grant", 1L)).isTrue()
        assertThat(dao.grantIfAbsent(50, "initial-grant", 2L)).isFalse()
        assertThat(dao.currentBalance().available).isEqualTo(50)
    }

    @Test
    fun reserve_debitsAvailable_andInsufficient_leavesStateUntouched() = runTest {
        dao.grantIfAbsent(50, "grant", 1L)

        val created = dao.reserve("p1", 10, createdAtMillis = 2L, expiresAtMillis = 100L)
        assertThat(created.status).isEqualTo(ReserveTxn.CREATED)
        assertThat(dao.currentBalance().available).isEqualTo(40)
        assertThat(dao.currentBalance().reserved).isEqualTo(10)

        val insufficient = dao.reserve("p2", 100, createdAtMillis = 3L, expiresAtMillis = 100L)
        assertThat(insufficient.status).isEqualTo(ReserveTxn.INSUFFICIENT)
        assertThat(dao.currentBalance().available).isEqualTo(40)
        assertThat(dao.findReservationByReference("p2")).isNull()
    }

    @Test
    fun reserve_isIdempotentPerReference_noDoubleCharge() = runTest {
        dao.grantIfAbsent(50, "grant", 1L)
        val first = dao.reserve("p1", 10, 2L, 100L)
        val replay = dao.reserve("p1", 10, 5L, 200L)

        assertThat(first.status).isEqualTo(ReserveTxn.CREATED)
        assertThat(replay.status).isEqualTo(ReserveTxn.REPLAYED)
        assertThat(dao.currentBalance().available).isEqualTo(40)
        val reserveRows = dao.findLedgerByReferenceAndType("p1", "RESERVE")
        assertThat(reserveRows).hasSize(1)
    }

    @Test
    fun reserve_differentAmountForSameReference_isConflictAndMovesNoTokens() = runTest {
        dao.grantIfAbsent(50, "grant", 1L)
        dao.reserve("p1", 10, 2L, 100L)

        val conflict = dao.reserve("p1", 20, 3L, 200L)
        assertThat(conflict.status).isEqualTo(ReserveTxn.CONFLICT)
        // A conflict is a read-only decision: the original hold amount and the balance are untouched.
        assertThat(conflict.reservation?.amount).isEqualTo(10)
        assertThat(dao.currentBalance().available).isEqualTo(40)
        assertThat(dao.findLedgerByReferenceAndType("p1", "RESERVE")).hasSize(1)
    }

    @Test
    fun releaseAllPending_returnsEveryHoldOnce_andIsStableOnReplay() = runTest {
        dao.grantIfAbsent(50, "grant", 1L)
        dao.reserve("p1", 10, 2L, 500L)
        dao.reserve("p2", 15, 3L, 500L)
        assertThat(dao.currentBalance().available).isEqualTo(25)

        assertThat(dao.releaseAllPending(nowMillis = 60L)).isEqualTo(2)
        assertThat(dao.currentBalance().available).isEqualTo(50)
        assertThat(dao.findPendingReservations()).isEmpty()
        // Re-running the sweep finds nothing pending and credits no further.
        assertThat(dao.releaseAllPending(nowMillis = 61L)).isEqualTo(0)
        assertThat(dao.currentBalance().available).isEqualTo(50)
    }

    @Test
    fun commit_finalizesHold_andRefusesToRechargeReleased() = runTest {
        dao.grantIfAbsent(50, "grant", 1L)
        dao.reserve("p1", 10, 2L, 100L)

        assertThat(dao.commit("p1")).isTrue()
        // Commit is a no-op the second time but still reports committed.
        assertThat(dao.commit("p1")).isTrue()
        assertThat(dao.currentBalance().available).isEqualTo(40)
        assertThat(dao.currentBalance().reserved).isEqualTo(0)

        // A committed spend can never be refunded.
        assertThat(dao.release("p1", 300L)).isFalse()
        assertThat(dao.currentBalance().available).isEqualTo(40)
    }

    @Test
    fun release_returnsTokensExactlyOnce() = runTest {
        dao.grantIfAbsent(50, "grant", 1L)
        dao.reserve("p1", 10, 2L, 100L)
        assertThat(dao.currentBalance().available).isEqualTo(40)

        assertThat(dao.release("p1", 300L)).isTrue()
        assertThat(dao.currentBalance().available).isEqualTo(50)

        // Second release must not credit a second time.
        assertThat(dao.release("p1", 301L)).isTrue()
        assertThat(dao.currentBalance().available).isEqualTo(50)
        val releaseRows = dao.findLedgerByReferenceAndType("p1", "RELEASE")
        assertThat(releaseRows).hasSize(1)
    }

    @Test
    fun expireStale_sweepsExpiredPendingHolds() = runTest {
        dao.grantIfAbsent(50, "grant", 1L)
        dao.reserve("p1", 10, 2L, 50L) // expires at 50
        assertThat(dao.currentBalance().available).isEqualTo(40)

        val swept = dao.expireStale(nowMillis = 60L)
        assertThat(swept).isEqualTo(1)
        assertThat(dao.currentBalance().available).isEqualTo(50)
        assertThat(dao.findReservationById("p1")?.state).isEqualTo("EXPIRED")

        // A still-pending hold under the deadline is not swept.
        dao.reserve("p2", 5, 61L, 500L)
        assertThat(dao.expireStale(nowMillis = 62L)).isEqualTo(0)
    }

    @Test
    fun availableAlwaysEqualsSumOfLedgerDeltas() = runTest {
        dao.grantIfAbsent(50, "grant", 1L)
        dao.reserve("p1", 10, 2L, 100L)
        dao.commit("p1")
        dao.reserve("p2", 7, 3L, 100L)
        dao.release("p2", 4L)

        val sum = dao.observeTransactions(1000).first().sumOf { it.deltaAvailable }
        assertThat(dao.currentBalance().available).isEqualTo(sum)
    }
}
