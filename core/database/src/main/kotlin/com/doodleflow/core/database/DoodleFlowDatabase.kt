package com.doodleflow.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.doodleflow.core.database.dao.CalibrationDao
import com.doodleflow.core.database.dao.ProjectDao
import com.doodleflow.core.database.dao.TemplateDao
import com.doodleflow.core.database.dao.TokenDao
import com.doodleflow.core.database.entity.CalibrationEntity
import com.doodleflow.core.database.entity.ProjectEntity
import com.doodleflow.core.database.entity.TemplateEntity
import com.doodleflow.core.database.entity.TokenLedgerEntity
import com.doodleflow.core.database.entity.TokenReservationEntity

/**
 * The single Room database for all persisted DoodleFlow state.
 *
 * Version 1 is the baseline schema: templates, projects, the token ledger + reservations, and the
 * calibration singleton. [DatabaseMigrations] owns the ordered migration list; the database is never built
 * with destructive fallback, so an unexpected version bump fails loudly instead of wiping user data.
 * [exportSchema] is on so schemas can be checked into `schemas/` and validated by migration tests.
 */
@Database(
    entities = [
        TemplateEntity::class,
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

    abstract fun templateDao(): TemplateDao

    abstract fun projectDao(): ProjectDao

    abstract fun tokenDao(): TokenDao

    abstract fun calibrationDao(): CalibrationDao

    companion object {
        const val VERSION: Int = 1
        const val NAME: String = "doodleflow.db"
    }
}
