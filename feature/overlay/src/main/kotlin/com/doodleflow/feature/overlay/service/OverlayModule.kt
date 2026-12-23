package com.doodleflow.feature.overlay.service

import com.doodleflow.core.domain.access.GestureDispatcher
import com.doodleflow.core.domain.access.ScreenMetricsProvider
import com.doodleflow.core.domain.engine.DrawingExecutionEngine
import com.doodleflow.core.domain.repository.CalibrationRepository
import com.doodleflow.core.domain.repository.SettingsRepository
import com.doodleflow.core.domain.repository.UsageRepository
import com.doodleflow.core.model.UsageEvent
import com.doodleflow.feature.overlay.session.OverlaySession
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@Module
@InstallIn(SingletonComponent::class)
abstract class OverlayModule {
    @Binds
    abstract fun gestureDispatcher(impl: AccessibilityGestureDispatcher): GestureDispatcher

    @Binds
    abstract fun screenMetricsProvider(impl: DisplayMetricsProvider): ScreenMetricsProvider

    companion object {
        @Provides
        @Singleton
        fun overlaySession(
            engine: DrawingExecutionEngine,
            calibrations: CalibrationRepository,
            settings: SettingsRepository,
            screen: ScreenMetricsProvider,
            notifier: FinishedNotifier,
            usage: UsageRepository,
        ): OverlaySession {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
            return OverlaySession(
                engine = engine,
                calibrations = calibrations,
                settings = settings,
                screen = screen,
                onFinished = { drawing ->
                    notifier.notifyFinished()
                    scope.launch { usage.record(UsageEvent.CanvasRun(drawing.pathCount)) }
                },
                scope = scope,
            )
        }
    }
}
