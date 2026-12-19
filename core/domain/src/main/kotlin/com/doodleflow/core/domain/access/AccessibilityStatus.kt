package com.doodleflow.core.domain.access

/** Whether the gesture-dispatch back end is usable right now. See `docs/ACCESSIBILITY_INTEGRATION.md`. */
enum class AccessibilityStatus {
    /** The service is not in the user's enabled-accessibility-services list. */
    NOT_ENABLED,

    /** Enabled in system settings but not bound yet (after enabling, or after a system kill). */
    ENABLED_NOT_CONNECTED,

    /** Bound and accepting gestures. */
    CONNECTED,
}
