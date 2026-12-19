package com.doodleflow.core.database

import androidx.room.migration.Migration

/**
 * Ordered Room migrations. Version 1 is the shipped baseline, so the list is empty. Every future schema
 * change must add a hand-written [Migration] here and bump [DoodleFlowDatabase.VERSION]; the database is
 * never built with `fallbackToDestructiveMigrationToPermanentDeleted` or `fallbackToDestructiveMigration`,
 * which would erase user projects, saved drawings, and the token ledger. Each migration is paired with a
 * MigrationTestHelper test that migrates the previous exported schema and asserts the new one matches.
 */
object DatabaseMigrations {
    val ALL: Array<Migration> = arrayOf(
        // Required shape for the next bump (illustrative, not active at v1):
        // private val MIGRATION_1_2 = object : Migration(1, 2) {
        //     override fun migrate(db: SupportSQLiteDatabase) {
        //         db.execSQL("ALTER TABLE projects ADD COLUMN draft_state TEXT NOT NULL DEFAULT 'IDLE'")
        //     }
        // }
    )
}
