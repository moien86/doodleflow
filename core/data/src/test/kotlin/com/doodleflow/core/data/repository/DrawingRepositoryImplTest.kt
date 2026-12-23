package com.doodleflow.core.data.repository

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.doodleflow.core.data.store.FileDrawingDataStore
import com.doodleflow.core.database.DoodleFlowDatabase
import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.DrawingPath
import com.doodleflow.core.model.DrawingPoint
import com.doodleflow.core.model.DrawingProject
import com.doodleflow.core.model.DrawingStyle
import com.doodleflow.core.model.ProcessedDrawing
import com.doodleflow.core.model.ProjectSource
import com.google.common.truth.Truth.assertThat
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DrawingRepositoryImplTest {
    private val directory = Files.createTempDirectory("drawings").toFile()
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), DoodleFlowDatabase::class.java).build()
    private val store = FileDrawingDataStore(directory, Dispatchers.IO)
    private val repository = DrawingRepositoryImpl(db.projectDao(), store) { 1L }
    private val drawing = ProcessedDrawing(listOf(DrawingPath(listOf(DrawingPoint(0f, 0f), DrawingPoint(1f, 1f)))), 1f)

    private fun project(id: String) =
        DrawingProject(id, "Us", ProjectSource.Template("heart"), DrawingStyle.SKETCH, DrawingComplexity.SIMPLE, 1L, 1L)

    @After
    fun tearDown() {
        db.close()
        directory.deleteRecursively()
    }

    @Test
    fun `a failed save leaves no file behind`() = runBlocking {
        db.openHelper.writableDatabase.execSQL("CREATE TRIGGER full BEFORE INSERT ON projects BEGIN SELECT RAISE(ABORT, 'full'); END")
        assertThrows(SQLiteConstraintException::class.java) { runBlocking { repository.createProject(project("a"), drawing) } }
        assertThat(repository.storageUsedBytes()).isEqualTo(0)
    }

    @Test
    fun `a drawing saved while everything is deleted is there completely or not at all`() = runBlocking {
        withContext(Dispatchers.Default) {
            repeat(10) { round ->
                (List(8) { async { repository.createProject(project("$round-$it"), drawing) } } + async { repository.deleteAllProjects() }).awaitAll()
            }
        }
        for (project in repository.observeProjects().first()) assertThat(repository.loadDrawing(project.id)).isEqualTo(drawing)
    }
}
