package com.doodleflow.core.database.di

import android.content.Context
import androidx.room.Room
import com.doodleflow.core.database.DoodleFlowDatabase
import com.doodleflow.core.database.Migrations
import com.doodleflow.core.database.dao.CalibrationDao
import com.doodleflow.core.database.dao.ProjectDao
import com.doodleflow.core.database.dao.TokenDao
import com.doodleflow.core.database.dao.UsageDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): DoodleFlowDatabase =
        Room.databaseBuilder(context, DoodleFlowDatabase::class.java, DoodleFlowDatabase.NAME)
            .addMigrations(*Migrations.ALL)
            .build()

    @Provides
    fun provideProjectDao(db: DoodleFlowDatabase): ProjectDao = db.projectDao()

    @Provides
    fun provideTokenDao(db: DoodleFlowDatabase): TokenDao = db.tokenDao()

    @Provides
    fun provideUsageDao(db: DoodleFlowDatabase): UsageDao = db.usageDao()

    @Provides
    fun provideCalibrationDao(db: DoodleFlowDatabase): CalibrationDao = db.calibrationDao()
}
