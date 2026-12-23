package com.doodleflow.core.domain.access

import com.doodleflow.core.domain.usecase.DrawingSource
import com.doodleflow.core.model.DrawingQuality

/**
 * What can be bought. A plan is paid once and ends by itself; the store has no subscriptions that renew. The ids must
 * exist as consumable products in the store's developer panel. The server has the same list.
 */
enum class PremiumPlan(val productId: String, val days: Int) {
    MONTHLY("premium_monthly", 30),
    YEARLY("premium_yearly", 365);

    val durationMillis: Long get() = days * 24L * 60 * 60 * 1000
}

/** [publicKey] checks the store's signatures. It comes from the developer panel; blank when nothing is sold. */
data class StoreConfig(val publicKey: String = "")

/** A plan with its price, written the way the store writes it. */
data class PlanOffer(val plan: PremiumPlan, val price: String)

data class Premium(
    /** Whether this build can sell Premium. */
    val isSold: Boolean = false,
    /** Whether the user has it now. Drawings cost no tokens then. */
    val isActive: Boolean = false,
    /** Null when it does not end, or is not active. */
    val endsAtMillis: Long? = null,
) {
    /** Where nothing can be bought, nothing is locked either. */
    private val opensEverything: Boolean get() = isActive || !isSold

    fun opens(quality: DrawingQuality): Boolean = opensEverything || quality == DrawingQuality.MAX

    /** [quality] only matters for photos; a template already is a drawing. */
    fun opens(source: DrawingSource, quality: DrawingQuality): Boolean = when (source) {
        is DrawingSource.Image -> opens(quality)
        is DrawingSource.Template -> opensEverything || !source.template.isPremium
    }
}
