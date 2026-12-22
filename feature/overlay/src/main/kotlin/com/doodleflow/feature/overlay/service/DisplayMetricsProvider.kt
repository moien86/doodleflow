package com.doodleflow.feature.overlay.service

import android.content.Context
import android.hardware.display.DisplayManager
import android.util.DisplayMetrics
import android.view.Display
import com.doodleflow.core.domain.access.ScreenMetricsProvider
import com.doodleflow.core.model.ScreenMetrics
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Full display size including system bars: the coordinate space of injected gestures. */
class DisplayMetricsProvider @Inject constructor(@ApplicationContext private val context: Context) : ScreenMetricsProvider {
    override fun current(): ScreenMetrics {
        val display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        val metrics = DisplayMetrics()
        // Deprecated in favour of WindowMetrics, which needs a visual context and API 30.
        @Suppress("DEPRECATION")
        display.getRealMetrics(metrics)
        return ScreenMetrics(metrics.widthPixels, metrics.heightPixels, metrics.densityDpi)
    }
}
