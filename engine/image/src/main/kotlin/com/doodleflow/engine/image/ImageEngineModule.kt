package com.doodleflow.engine.image

import com.doodleflow.core.domain.engine.ImageProcessingEngine
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal interface ImageEngineModule {
    @Binds
    fun imageProcessingEngine(impl: AndroidImageProcessingEngine): ImageProcessingEngine
}
