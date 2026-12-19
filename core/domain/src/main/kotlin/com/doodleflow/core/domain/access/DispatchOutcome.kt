package com.doodleflow.core.domain.access

/** Result of one [GestureDispatcher.dispatch], mirroring `GestureResultCallback`. */
sealed interface DispatchOutcome {
    /** The gesture ran to completion. */
    data object Completed : DispatchOutcome

    /**
     * The platform cancelled the gesture. [byUser] mirrors `onCancelled(isCancelledByUser)`:
     * true when the user interrupted it (e.g. the accessibility shortcut), false when the system did
     * (event-stream timeout, another window taking over).
     */
    data class Cancelled(val byUser: Boolean) : DispatchOutcome

    /** The gesture never entered the queue: service disconnected, or the stroke exceeded platform limits. */
    data object NotDispatched : DispatchOutcome
}
