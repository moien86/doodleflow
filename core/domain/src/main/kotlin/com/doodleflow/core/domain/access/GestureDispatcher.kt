package com.doodleflow.core.domain.access

import com.doodleflow.core.model.GestureStroke
import kotlinx.coroutines.flow.StateFlow

/**
 * The only way the app puts a touch on screen. Implemented in `:feature:overlay` by the accessibility service;
 * see `docs/ACCESSIBILITY_INTEGRATION.md`.
 */
interface GestureDispatcher {
    /** True while the system has our accessibility service bound, i.e. gestures can be sent. */
    val isConnected: StateFlow<Boolean>

    /** Replays [stroke] as one continuous touch and suspends until the platform reports how it ended. */
    suspend fun dispatch(stroke: GestureStroke): DispatchOutcome
}
