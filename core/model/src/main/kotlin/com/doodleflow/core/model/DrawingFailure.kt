package com.doodleflow.core.model

/** Why a run stopped early. Machine-readable so UI can localise and telemetry can group. */
enum class DrawingFailure {
    /** Calibration is missing, off-screen, or was captured on a different display configuration. */
    CALIBRATION_INVALID,

    /** The gesture dispatcher (accessibility service) is not connected. */
    DISPATCHER_UNAVAILABLE,

    /** The platform refused the gesture (duration/stroke limits, or the user cancelled it). */
    DISPATCH_REJECTED,

    /** The calibrated canvas stopped accepting input, e.g. the target app navigated away. */
    CANVAS_NOT_READY,

    /** The run was interrupted by process death or the app was killed mid-stroke. */
    INTERRUPTED,
}
