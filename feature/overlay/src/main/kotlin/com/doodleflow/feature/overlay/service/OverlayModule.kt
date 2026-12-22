package com.doodleflow.feature.overlay.service

import com.doodleflow.core.domain.access.GestureDispatcher
import com.doodleflow.core.domain.access.ScreenMetricsProvider
import com.doodleflow.core.domain.engine.DrawingExecutionEngine
import com.doodleflow.core.domain.repository.CalibrationRepository
import com.doodleflow.core.domain.repository.SettingsRepository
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
        ): OverlaySession = OverlaySession(
            engine = engine,
            calibrations = calibrations,
            settings = settings,
            screen = screen,
            onFinished = notifier::notifyFinished,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
        )
    }
}
