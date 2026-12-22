package com.doodleflow.core.domain.access

/** Result of one [GestureDispatcher.dispatch]. */
enum class DispatchOutcome {
    COMPLETED,

    /** The gesture was interrupted, normally because the user touched the screen. */
    CANCELLED,

    /** The platform refused the gesture; nothing was drawn. */
    NOT_DISPATCHED,
}
