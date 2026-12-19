package com.doodleflow.core.model

/**
 * Named execution tempo chosen by the user.
 * Concrete timings come from `com.doodleflow.core.domain.execution.SpeedProfiles`; never invent numbers here.
 */
enum class DrawingSpeed { FAST, NATURAL, DETAILED }
