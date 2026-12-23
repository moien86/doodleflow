package com.doodleflow.core.domain.access

import com.doodleflow.core.model.ScreenMetrics

/** Physical metrics of the display as it is right now. */
fun interface ScreenMetricsProvider {
    fun current(): ScreenMetrics
}
