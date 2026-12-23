package com.doodleflow.core.designsystem.component

/**
 * What the user must read before being sent to the accessibility settings. Google Play requires this disclosure
 * inside the app, so every entry point shows the same text.
 */
object AccessibilityDisclosure {
    const val TEXT =
        "DoodleFlow uses Android's accessibility service to draw for you: it performs touch strokes on the canvas " +
            "you choose, only after you press Start. It also notices when another app comes to the front, so it can " +
            "pause. It does not read your screen, and it collects and shares nothing."
}
