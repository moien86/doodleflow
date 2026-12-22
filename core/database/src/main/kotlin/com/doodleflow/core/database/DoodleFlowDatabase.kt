package com.doodleflow.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.doodleflow.core.database.dao.CalibrationDao
import com.doodleflow.core.database.dao.ProjectDao
import com.doodleflow.core.database.dao.TokenDao
import com.doodleflow.core.database.entity.CalibrationEntity
import com.doodleflow.core.database.entity.ProjectEntity
import com.doodleflow.core.database.entity.TokenLedgerEntity
import com.doodleflow.core.database.entity.TokenReservationEntity

/**
 * All persisted app state. There is no destructive fallback: a schema change must bump [VERSION] and add a
 * migration in `DatabaseModule`, otherwise user drawings and the token ledger would be lost.
 */
@Database(
    entities = [
        ProjectEntity::class,
        TokenLedgerEntity::class,
        TokenReservationEntity::class,
        CalibrationEntity::class,
    ],
    version = DoodleFlowDatabase.VERSION,
    exportSchema = true,
)
@TypeConverters(DatabaseConverters::class)
abstract class DoodleFlowDatabase : RoomDatabase() {


    abstract fun projectDao(): ProjectDao

    abstract fun tokenDao(): TokenDao

    abstract fun calibrationDao(): CalibrationDao

    companion object {
        const val VERSION: Int = 1
        const val NAME: String = "doodleflow.db"
    }
}
