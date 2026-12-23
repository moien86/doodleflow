package com.doodleflow.core.domain.engine

import com.doodleflow.core.domain.access.PlanOffer
import com.doodleflow.core.domain.access.PremiumPlan

/** The app store that sells Premium. Problems are thrown as `DoodleFlowException.Store`. */
interface PremiumStore {
    /** False in builds that were made without the key of a store. */
    val isAvailable: Boolean

    /** The plans that exist in the store, with prices. */
    suspend fun offers(): List<PlanOffer>

    /** Everything bought and not [consume]d, on any phone with the same store account. Also what has ended. */
    suspend fun purchases(): List<StorePurchase>

    /** Shows the store's payment page. Null when the user went back. */
    suspend fun buy(plan: PremiumPlan): StorePurchase?

    /** Takes a purchase that has ended out of the store, so the same plan can be bought again. */
    suspend fun consume(purchase: StorePurchase)
}

/** A payment the store signed: [receipt] is JSON from the store, exactly as [signature] was made for it. */
data class StorePurchase(
    val plan: PremiumPlan,
    val purchasedAtMillis: Long,
    val token: String,
    val receipt: String,
    val signature: String,
) {
    val endsAtMillis: Long get() = purchasedAtMillis + plan.durationMillis
}
