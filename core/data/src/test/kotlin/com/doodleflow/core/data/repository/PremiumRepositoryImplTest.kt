package com.doodleflow.core.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.doodleflow.core.common.DoodleFlowException
import com.doodleflow.core.data.remote.ServerClient
import com.doodleflow.core.domain.access.PlanOffer
import com.doodleflow.core.domain.access.Premium
import com.doodleflow.core.domain.access.PremiumPlan
import com.doodleflow.core.domain.access.ServerConfig
import com.doodleflow.core.domain.engine.StorePurchase
import com.doodleflow.core.domain.engine.PremiumStore
import com.doodleflow.core.domain.pricing.TokenPolicy
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PremiumRepositoryImplTest {
    private class FakeStore(override val isAvailable: Boolean = true) : PremiumStore {
        var purchases: List<StorePurchase>? = emptyList()
        var bought: StorePurchase? = null
        override suspend fun offers() = listOf(PlanOffer(PremiumPlan.MONTHLY, "1"))
        override suspend fun purchases() = purchases ?: throw DoodleFlowException.Store("away")
        override suspend fun buy(plan: PremiumPlan) = bought
        override suspend fun consume(purchase: StorePurchase) { purchases = purchases.orEmpty() - purchase }
    }

    private val server = MockWebServer().apply { start() }
    private val store = FakeStore()
    private var now = 1_000_000_000_000L
    private val purchase = StorePurchase(PremiumPlan.MONTHLY, now, "token", """{"productId":"premium_monthly"}""", "c2ln")
    private val day = 24L * 60 * 60 * 1000

    /** A new instance is what a restarted app sees. */
    private fun repository(
        store: PremiumStore = this.store,
        config: ServerConfig = ServerConfig(),
        policy: TokenPolicy = TokenPolicy(),
    ) = PremiumRepositoryImpl(
        ApplicationProvider.getApplicationContext<Context>(), store, ServerClient(config), config, policy, { now }, Dispatchers.IO,
    )

    private val online = ServerConfig("http://127.0.0.1:${server.port}", "9.9")

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun `follows what the store says`() = runBlocking {
        val repository = repository()
        assertThat(repository.premium.value).isEqualTo(Premium(isSold = true, isActive = false))
        store.purchases = listOf(purchase)
        repository.refresh()
        assertThat(repository.premium.value).isEqualTo(Premium(isSold = true, isActive = true, endsAtMillis = now + 30 * day))
        store.purchases = emptyList()
        repository.refresh()
        assertThat(repository.premium.value.isActive).isFalse()
        assertThat(repository().premium.value.isActive).isFalse()
    }

    @Test
    fun `offline the plan lasts until its end`() = runBlocking {
        store.purchases = listOf(purchase)
        repository().refresh()
        store.purchases = null
        now += 30 * day - 1
        repository().let { it.refresh(); assertThat(it.premium.value.isActive).isTrue() }
        now += 1
        repository().let { it.refresh(); assertThat(it.premium.value).isEqualTo(Premium(isSold = true)) }
        now -= 40 * day // The clock was set back to before the purchase.
        assertThat(repository().premium.value.isActive).isFalse()
    }

    @Test
    fun `a plan that ended is taken out of the store only when it is bought again`() = runBlocking {
        store.purchases = listOf(purchase)
        val repository = repository()
        // Already active: nothing is sold twice.
        assertThat(repository.buy(PremiumPlan.MONTHLY)).isTrue()
        now += 31 * day
        repository.refresh()
        assertThat(repository.premium.value.isActive).isFalse()
        assertThat(store.purchases).hasSize(1)
        store.bought = purchase.copy(purchasedAtMillis = now, token = "second")
        assertThat(repository.buy(PremiumPlan.MONTHLY)).isTrue()
        assertThat(store.purchases).isEmpty()
        assertThat(repository.premium.value.endsAtMillis).isEqualTo(now + 30 * day)
    }

    @Test
    fun `the plan that lasts longest counts`() = runBlocking {
        store.purchases = listOf(purchase, purchase.copy(plan = PremiumPlan.YEARLY))
        val repository = repository()
        repository.refresh()
        assertThat(repository.premium.value.endsAtMillis).isEqualTo(now + 365 * day)
    }

    @Test
    fun `the server can refuse a purchase but its absence costs the user nothing`() = runBlocking {
        store.purchases = listOf(purchase)
        val repository = repository(config = online)
        server.enqueue(MockResponse().setResponseCode(402))
        repository.refresh()
        assertThat(repository.premium.value.isActive).isFalse()
        val request = server.takeRequest()
        assertThat(request.path).isEqualTo("/v1/purchases")
        assertThat(request.getHeader("Authorization")).isNull()
        val body = JSONObject(request.body.readUtf8())
        assertThat(body.getString("receipt")).isEqualTo(purchase.receipt)
        assertThat(body.getString("signature")).isEqualTo("c2ln")

        server.enqueue(MockResponse().setResponseCode(204))
        repository.refresh()
        assertThat(repository.premium.value.isActive).isTrue()
        server.enqueue(MockResponse().setResponseCode(500))
        repository.refresh()
        assertThat(repository.premium.value.isActive).isTrue()
    }

    @Test
    fun `buying opens premium, going back does not`() = runBlocking {
        val repository = repository(config = online)
        assertThat(repository.buy(PremiumPlan.MONTHLY)).isFalse()
        assertThat(repository.premium.value.isActive).isFalse()
        store.bought = purchase
        server.enqueue(MockResponse().setResponseCode(402))
        assertThrows(DoodleFlowException.Store::class.java) { runBlocking { repository.buy(PremiumPlan.MONTHLY) } }
        server.enqueue(MockResponse().setResponseCode(204))
        assertThat(repository.buy(PremiumPlan.MONTHLY)).isTrue()
        assertThat(repository().premium.value.isActive).isTrue()
    }

    @Test
    fun `personal builds have everything and builds without a store lock nothing`() = runBlocking {
        val personal = repository(policy = TokenPolicy(isUnlimited = true))
        store.purchases = emptyList()
        personal.refresh()
        assertThat(personal.premium.value).isEqualTo(Premium(isSold = false, isActive = true))
        val unsold = repository(store = FakeStore(isAvailable = false))
        unsold.refresh()
        assertThat(unsold.premium.value).isEqualTo(Premium())
    }
}
