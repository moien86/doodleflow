package com.doodleflow.core.domain.repository

import com.doodleflow.core.domain.access.PlanOffer
import com.doodleflow.core.domain.access.Premium
import com.doodleflow.core.domain.access.PremiumPlan
import kotlinx.coroutines.flow.StateFlow

interface PremiumRepository {
    val premium: StateFlow<Premium>

    /** Asks the store what was bought. Keeps what is known when the store cannot be reached. */
    suspend fun refresh()

    /** Throws `DoodleFlowException.Store` when the store cannot be reached. */
    suspend fun offers(): List<PlanOffer>

    /** True when Premium is active afterwards, false when the user went back. Throws like [offers]. */
    suspend fun buy(plan: PremiumPlan): Boolean
}
