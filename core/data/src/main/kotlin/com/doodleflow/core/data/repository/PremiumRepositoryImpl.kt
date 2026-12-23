package com.doodleflow.core.data.repository

import android.content.Context
import android.util.Log
import com.doodleflow.core.common.DoodleFlowException
import com.doodleflow.core.data.remote.ServerClient
import com.doodleflow.core.data.support.IoDispatcher
import com.doodleflow.core.data.support.TimeProvider
import com.doodleflow.core.domain.access.PlanOffer
import com.doodleflow.core.domain.access.Premium
import com.doodleflow.core.domain.access.PremiumPlan
import com.doodleflow.core.domain.access.ServerConfig
import com.doodleflow.core.domain.engine.StorePurchase
import com.doodleflow.core.domain.engine.PremiumStore
import com.doodleflow.core.domain.pricing.TokenPolicy
import com.doodleflow.core.domain.repository.PremiumRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The store knows what was bought, and the server can refuse a purchase. A purchase stays in the store until its plan
 * is bought again, so it comes back after a new installation and on another phone. Offline, the last answer counts.
 */
@Singleton
class PremiumRepositoryImpl @Inject constructor(
    @ApplicationContext context: Context,
    private val store: PremiumStore,
    private val client: ServerClient,
    private val config: ServerConfig,
    private val policy: TokenPolicy,
    private val time: TimeProvider,
    @IoDispatcher private val io: CoroutineDispatcher,
) : PremiumRepository {
    private val preferences = context.getSharedPreferences("premium", Context.MODE_PRIVATE)
    private val mutex = Mutex()
    private val _premium = MutableStateFlow(remembered())
    override val premium: StateFlow<Premium> = _premium.asStateFlow()

    override suspend fun refresh() {
        if (policy.isUnlimited || !store.isAvailable) return
        mutex.withLock {
            try {
                settle(store.purchases())
            } catch (error: DoodleFlowException.Store) {
                Log.i("DoodleFlow", "The store did not answer: ${error.message}")
                _premium.value = remembered()
            }
        }
    }

    override suspend fun offers(): List<PlanOffer> = store.offers()

    override suspend fun buy(plan: PremiumPlan): Boolean = mutex.withLock {
        val owned = store.purchases()
        settle(owned)
        if (_premium.value.isActive) return true
        // The store sells a plan only once while the last purchase of it is still there.
        owned.filter { it.plan == plan && it.endsAtMillis <= time.nowMillis() }.forEach { store.consume(it) }
        val purchase = store.buy(plan) ?: return false
        settle(listOf(purchase))
        if (!_premium.value.isActive) {
            throw DoodleFlowException.Store("This purchase could not be confirmed. Please check the date of your phone, or contact support.")
        }
        true
    }

    private suspend fun settle(purchases: List<StorePurchase>) {
        val now = time.nowMillis()
        val best = purchases
            .filter { now in it.purchasedAtMillis - CLOCK_TOLERANCE_MILLIS until it.endsAtMillis }
            .sortedByDescending { it.endsAtMillis }
            .firstOrNull { isAccepted(it) }
        preferences.edit().clear().apply {
            if (best != null) putLong(CONFIRMED_AT, now).putLong(ENDS_AT, best.endsAtMillis)
        }.apply()
        _premium.value = Premium(isSold = true, isActive = best != null, endsAtMillis = best?.endsAtMillis)
    }

    /** The store's signature has been checked already, so a server that is away does not take anything from the user. */
    private suspend fun isAccepted(purchase: StorePurchase): Boolean {
        if (config.url.isEmpty()) return true
        return withContext(io) {
            try {
                client.checkPurchase(purchase)
            } catch (error: IOException) {
                Log.i("DoodleFlow", "The server could not check the purchase: ${error.message}")
                true
            }
        }
    }

    private fun remembered(): Premium {
        if (policy.isUnlimited) return Premium(isSold = false, isActive = true)
        if (!store.isAvailable) return Premium()
        val endsAt = preferences.getLong(ENDS_AT, 0)
        // Setting the clock back must not make a plan last longer.
        val isActive = time.nowMillis() in preferences.getLong(CONFIRMED_AT, 0) - CLOCK_TOLERANCE_MILLIS until endsAt
        return Premium(isSold = true, isActive = isActive, endsAtMillis = endsAt.takeIf { isActive })
    }

    private companion object {
        const val CONFIRMED_AT = "confirmed_at"
        const val ENDS_AT = "ends_at"

        /** Clocks of phones are rarely exact. */
        const val CLOCK_TOLERANCE_MILLIS = 24L * 60 * 60 * 1000
    }
}
