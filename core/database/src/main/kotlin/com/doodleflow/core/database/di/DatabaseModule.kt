package com.doodleflow.core.database.di

import android.content.Context
import androidx.room.Room
import com.doodleflow.core.database.DatabaseMigrations
import com.doodleflow.core.database.DoodleFlowDatabase
import com.doodleflow.core.database.dao.CalibrationDao
import com.doodleflow.core.database.dao.ProjectDao
import com.doodleflow.core.database.dao.TemplateDao
import com.doodleflow.core.database.dao.TokenDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Provides the singleton Room database and its DAOs. Built with [DatabaseMigrations.ALL] and no destructive
 * fallback, so an un-migrated version bump fails fast instead of resetting user data.
 */
@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): DoodleFlowDatabase =
        Room.databaseBuilder(context, DoodleFlowDatabase::class.java, DoodleFlowDatabase.NAME)
            .addMigrations(*DatabaseMigrations.ALL)
            .build()

    @Provides
    fun provideTemplateDao(db: DoodleFlowDatabase): TemplateDao = db.templateDao()

    @Provides
    fun provideProjectDao(db: DoodleFlowDatabase): ProjectDao = db.projectDao()

    @Provides
    fun provideTokenDao(db: DoodleFlowDatabase): TokenDao = db.tokenDao()

    @Provides
    fun provideCalibrationDao(db: DoodleFlowDatabase): CalibrationDao = db.calibrationDao()
}
