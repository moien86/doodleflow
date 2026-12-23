package com.doodleflow.core.data.di

import android.content.Context
import com.doodleflow.core.data.repository.CalibrationRepositoryImpl
import com.doodleflow.core.data.repository.DrawingRepositoryImpl
import com.doodleflow.core.data.repository.PreferencesSettingsRepository
import com.doodleflow.core.data.repository.PremiumRepositoryImpl
import com.doodleflow.core.data.repository.TemplateRepositoryImpl
import com.doodleflow.core.data.repository.TokenRepositoryImpl
import com.doodleflow.core.data.repository.UsageRepositoryImpl
import com.doodleflow.core.data.store.DrawingDataStore
import com.doodleflow.core.data.store.FileDrawingDataStore
import com.doodleflow.core.data.support.IoDispatcher
import com.doodleflow.core.data.support.SystemTimeProvider
import com.doodleflow.core.data.support.TimeProvider
import com.doodleflow.core.domain.repository.CalibrationRepository
import com.doodleflow.core.domain.repository.DrawingRepository
import com.doodleflow.core.domain.repository.PremiumRepository
import com.doodleflow.core.domain.repository.SettingsRepository
import com.doodleflow.core.domain.repository.TemplateRepository
import com.doodleflow.core.domain.repository.TokenRepository
import com.doodleflow.core.domain.repository.UsageRepository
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

@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {

    @Binds
    abstract fun bindUsageRepository(impl: UsageRepositoryImpl): UsageRepository

    @Binds
    @Singleton
    abstract fun bindTokenRepository(impl: TokenRepositoryImpl): TokenRepository

    @Binds
    @Singleton
    abstract fun bindDrawingRepository(impl: DrawingRepositoryImpl): DrawingRepository

    @Binds
    @Singleton
    abstract fun bindCalibrationRepository(impl: CalibrationRepositoryImpl): CalibrationRepository

    @Binds
    abstract fun bindPremiumRepository(impl: PremiumRepositoryImpl): PremiumRepository

    @Binds
    abstract fun bindTemplateRepository(impl: TemplateRepositoryImpl): TemplateRepository

    @Binds
    abstract fun bindSettingsRepository(impl: PreferencesSettingsRepository): SettingsRepository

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
