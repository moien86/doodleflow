package com.doodleflow.core.domain.access

import com.doodleflow.core.model.GestureStroke
import kotlinx.coroutines.flow.Flow

/**
 * The only way anything in DoodleFlow puts a touch on screen, so that `:engine:drawing` never touches
 * `AccessibilityService`, `GestureDescription`, or any target-app detail.
 *
 * The implementation is the `AccessibilityService` subclass in `:feature:overlay` (`service/`, owned by
 * Dev 5) and is bound with Hilt there; `:engine:drawing` injects only this interface.
 * See `docs/ACCESSIBILITY_INTEGRATION.md` for the manifest, metadata and permission flow.
 */
interface GestureDispatcher {
    /** Current usability. Emits the current value on collection and on every connect or disconnect. */
    fun observeStatus(): Flow<AccessibilityStatus>

    fun currentStatus(): AccessibilityStatus

    /** Cheap pre-flight check; equivalent to `currentStatus() == CONNECTED`. */
    fun isReady(): Boolean

    /**
     * Replays [stroke] as one continuous touch and suspends until it finishes.
     * Implementations must split any stroke that exceeds the platform's per-gesture path-length or
     * duration limits, and must never report [DispatchOutcome.Completed] for a gesture that was not run.
     */
    suspend fun dispatch(stroke: GestureStroke): DispatchOutcome

    /** Best-effort release of the finger if the platform allows it; safe to call when idle. */
    fun cancelActiveStroke()
}
