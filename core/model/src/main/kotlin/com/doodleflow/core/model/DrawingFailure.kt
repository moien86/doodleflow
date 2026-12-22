package com.doodleflow.core.model

/** Why a canvas run ended early. */
enum class DrawingFailure {
    /** The accessibility service disconnected during the run. */
    DISPATCHER_UNAVAILABLE,

    /** The platform refused to perform a gesture. */
    DISPATCH_REJECTED,
}
