package com.doodleflow.core.data.di

import android.content.Context
import com.doodleflow.core.data.repository.CalibrationRepositoryImpl
import com.doodleflow.core.data.repository.DrawingRepositoryImpl
import com.doodleflow.core.data.repository.TokenRepositoryImpl
import com.doodleflow.core.data.store.DrawingDataStore
import com.doodleflow.core.data.store.FileDrawingDataStore
import com.doodleflow.core.data.support.IoDispatcher
import com.doodleflow.core.data.support.SystemTimeProvider
import com.doodleflow.core.data.support.TimeProvider
import com.doodleflow.core.domain.repository.CalibrationRepository
import com.doodleflow.core.domain.repository.DrawingRepository
import com.doodleflow.core.domain.repository.TokenRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * Wires the `:core:data` implementations to the `:core:domain` repository interfaces and supplies the file
 * store, clock, and IO dispatcher. Nothing here references Room entities or DAO internals beyond the injected
 * DAOs, so the persistence format stays encapsulated behind the domain contracts.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {

    @Binds
    @Singleton
    abstract fun bindTokenRepository(impl: TokenRepositoryImpl): TokenRepository

    @Binds
    @Singleton
    abstract fun bindDrawingRepository(impl: DrawingRepositoryImpl): DrawingRepository

    @Binds
    @Singleton
    abstract fun bindCalibrationRepository(impl: CalibrationRepositoryImpl): CalibrationRepository

    companion object {
        @Provides
        @Singleton
        fun provideTimeProvider(): TimeProvider = SystemTimeProvider

        @Provides
        @IoDispatcher
        fun provideIoDispatcher(): CoroutineDispatcher = Dispatchers.IO

        /** Stroke payloads live under `filesDir/drawings`, private to the app and cleared with uninstall. */
        @Provides
        @Singleton
        fun provideDrawingDataStore(
            @ApplicationContext context: Context,
            @IoDispatcher io: CoroutineDispatcher,
        ): DrawingDataStore = FileDrawingDataStore(File(context.filesDir, "drawings"), io)
    }
}
