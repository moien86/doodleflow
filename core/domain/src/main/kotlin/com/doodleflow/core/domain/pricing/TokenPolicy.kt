package com.doodleflow.core.domain.pricing

/** Whether this build charges for drawings. [isUnlimited] is for personal builds; see `app/build.gradle.kts`. */
data class TokenPolicy(val isUnlimited: Boolean = false)
