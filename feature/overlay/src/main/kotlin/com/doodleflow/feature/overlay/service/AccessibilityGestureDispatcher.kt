package com.doodleflow.feature.overlay.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import com.doodleflow.core.domain.access.DispatchOutcome
import com.doodleflow.core.domain.access.GestureDispatcher
import com.doodleflow.core.model.GestureStroke
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** Sends strokes through the bound accessibility service. */
@Singleton
class AccessibilityGestureDispatcher @Inject constructor() : GestureDispatcher {
    private val _isConnected = MutableStateFlow(false)
    override val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private var service: AccessibilityService? = null

    /** The platform cancels a gesture when the next one arrives, so they must not overlap. */
    private val oneAtATime = Mutex()

    fun attach(service: AccessibilityService) {
        this.service = service
        _isConnected.value = true
    }

    fun detach() {
        service = null
        _isConnected.value = false
    }

    override suspend fun dispatch(stroke: GestureStroke): DispatchOutcome = oneAtATime.withLock {
        val service = service ?: return DispatchOutcome.NOT_DISPATCHED
        val duration = stroke.durationMillis.coerceAtMost(GestureDescription.getMaxGestureDuration())
        // The callback never comes if the service dies during the gesture.
        withTimeoutOrNull(duration + CALLBACK_GRACE_MILLIS) { service.perform(stroke.toGesture(duration)) }
            ?: DispatchOutcome.NOT_DISPATCHED
    }

    private suspend fun AccessibilityService.perform(gesture: GestureDescription): DispatchOutcome =
        suspendCancellableCoroutine { continuation ->
            val callback = object : AccessibilityService.GestureResultCallback() {
                override fun onCompleted(description: GestureDescription?) = finish(DispatchOutcome.COMPLETED)

                override fun onCancelled(description: GestureDescription?) = finish(DispatchOutcome.CANCELLED)

                private fun finish(outcome: DispatchOutcome) {
                    if (continuation.isActive) continuation.resume(outcome)
                }
            }
            if (!dispatchGesture(gesture, callback, null) && continuation.isActive) {
                continuation.resume(DispatchOutcome.NOT_DISPATCHED)
            }
        }

    private fun GestureStroke.toGesture(duration: Long): GestureDescription {
        val path = Path()
        path.moveTo(points[0].xPx, points[0].yPx)
        for (i in 1 until points.size) path.lineTo(points[i].xPx, points[i].yPx)
        return GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, duration))
            .build()
    }

    private companion object {
        const val CALLBACK_GRACE_MILLIS = 3_000L
    }
}
