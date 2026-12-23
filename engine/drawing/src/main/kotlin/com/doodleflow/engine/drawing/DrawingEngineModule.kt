package com.doodleflow.engine.drawing

import com.doodleflow.core.domain.access.GestureDispatcher
import com.doodleflow.core.domain.access.ScreenMetricsProvider
import com.doodleflow.core.domain.engine.DrawingExecutionEngine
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
internal object DrawingEngineModule {
    @Provides
    @Singleton
    fun drawingExecutionEngine(dispatcher: GestureDispatcher, screen: ScreenMetricsProvider): DrawingExecutionEngine =
        GestureDrawingEngine(dispatcher, screen, CoroutineScope(SupervisorJob() + Dispatchers.Main))
}
