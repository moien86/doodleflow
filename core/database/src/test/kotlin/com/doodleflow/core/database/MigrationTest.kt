package com.doodleflow.core.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.doodleflow.core.database.mapper.toDomain
import com.doodleflow.core.model.DrawingQuality
import com.google.common.truth.Truth.assertThat
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Upgrades a database as an older app version left it, built from the schema that version exported. */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun createVersion1(): SQLiteDatabase {
        val file = context.getDatabasePath(DoodleFlowDatabase.NAME).apply { parentFile?.mkdirs() }
        val schema = JSONObject(File("schemas/com.doodleflow.core.database.DoodleFlowDatabase/1.json").readText()).getJSONObject("database")
        val db = SQLiteDatabase.openOrCreateDatabase(file, null)
        val entities = schema.getJSONArray("entities")
        for (i in 0 until entities.length()) {
            val entity = entities.getJSONObject(i)
            fun run(sql: String) = db.execSQL(sql.replace("\${TABLE_NAME}", entity.getString("tableName")))
            run(entity.getString("createSql"))
            val indices = entity.optJSONArray("indices") ?: continue
            for (k in 0 until indices.length()) run(indices.getJSONObject(k).getString("createSql"))
        }
        val setup = schema.getJSONArray("setupQueries")
        for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
        db.version = 1
        return db
    }

    @Test
    fun drawingsAndTokensSurviveTheUpgrade() = runBlocking {
        createVersion1().use { db ->
            for ((id, type) in listOf("photo" to "IMAGE", "cat" to "TEMPLATE")) {
                db.execSQL(
                    "INSERT INTO projects (id, name, source_type, source_value, style, complexity, drawing_ref, created_at_millis, " +
                        "updated_at_millis, is_favorite) VALUES ('$id', 'Us', '$type', 'x', 'SKETCH', 'MEDIUM', 'ref', 1, 1, 1)",
                )
            }
        }
        val db = Room.databaseBuilder(context, DoodleFlowDatabase::class.java, DoodleFlowDatabase.NAME)
            .addMigrations(*Migrations.ALL).build()
        // Opening also makes Room compare the migrated tables with the ones it expects.
        val projects = db.projectDao().observeProjects().first().map { it.toDomain() }.associateBy { it.id }
        assertThat(projects.keys).containsExactly("photo", "cat")
        assertThat(projects.getValue("photo").quality).isEqualTo(DrawingQuality.MAX)
        assertThat(projects.getValue("photo").isFavorite).isTrue()
        assertThat(projects.getValue("cat").quality).isNull()
        assertThat(db.usageDao().oldest(5)).isEmpty()
        db.close()
    }
}
