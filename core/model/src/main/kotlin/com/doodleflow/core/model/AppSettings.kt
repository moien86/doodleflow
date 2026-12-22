package com.doodleflow.core.model

enum class ThemeMode { LIGHT, DARK, SYSTEM }

/** User preferences, stored on the device only. */
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val displayName: String = "",
    val drawingSpeed: DrawingSpeed = DrawingSpeed.NATURAL,
)
