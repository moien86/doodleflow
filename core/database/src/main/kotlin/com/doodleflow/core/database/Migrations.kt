package com.doodleflow.core.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Every step from an older installed version. Never edit one that has shipped. */
object Migrations {
    /** Quality of a creation, and the outbox for usage events. Photos traced before had the pipeline now called MAX. */
    val FROM_1_TO_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE projects ADD COLUMN quality TEXT")
            db.execSQL("UPDATE projects SET quality = 'MAX' WHERE source_type = 'IMAGE'")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS usage_events (id TEXT NOT NULL, payload TEXT NOT NULL, " +
                    "created_at_millis INTEGER NOT NULL, PRIMARY KEY(id))",
            )
        }
    }

    val ALL = arrayOf(FROM_1_TO_2)
}
