package com.doodleflow.core.database.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.doodleflow.core.database.DoodleFlowDatabase
import com.doodleflow.core.database.mapper.toDomain
import com.doodleflow.core.database.mapper.toEntity
import com.doodleflow.core.model.BrushConfiguration
import com.doodleflow.core.model.BrushTrack
import com.doodleflow.core.model.CanvasBounds
import com.doodleflow.core.model.CanvasConfiguration
import com.doodleflow.core.model.ColorPaletteConfiguration
import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.DrawingProject
import com.doodleflow.core.model.DrawingStyle
import com.doodleflow.core.model.OverlayCalibration
import com.doodleflow.core.model.ProjectSource
import com.doodleflow.core.model.ScreenMetrics
import com.doodleflow.core.model.ScreenPoint
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Persistence + recoverability tests for projects and calibration against a real in-memory Room database.
 * Verifies that rows survive a read-back (the "recoverable after application restart" guarantee, approximated
 * here by re-querying) and that ordering/reference updates behave. Requires a full Android build to run.
 */
@RunWith(RobolectricTestRunner::class)
class PersistenceDaoTest {
    private lateinit var db: DoodleFlowDatabase
    private lateinit var projects: ProjectDao
    private lateinit var calibration: CalibrationDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, DoodleFlowDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        projects = db.projectDao()
        calibration = db.calibrationDao()
    }

    @After
    fun tearDown() = db.close()

    private fun project(id: String, name: String, created: Long, updated: Long) = DrawingProject(
        id = id,
        name = name,
        source = ProjectSource.Image("content://img/$id"),
        style = DrawingStyle.SKETCH,
        complexity = DrawingComplexity.MEDIUM,
        createdAtMillis = created,
        updatedAtMillis = updated,
    )

    @Test
    fun projectRoundTripsThroughDao() = runTest {
        val original = project("p1", "Sunset", 10L, 20L)
        projects.upsert(original.toEntity(drawingRef = null))
        assertThat(projects.findById("p1")?.toDomain()).isEqualTo(original)
    }

    @Test
    fun projectsListedNewestModifiedFirst() = runTest {
        projects.upsert(project("a", "A", 1L, 5L).toEntity(null))
        projects.upsert(project("b", "B", 1L, 9L).toEntity(null))
        projects.upsert(project("c", "C", 1L, 7L).toEntity(null))
        val order = projects.observeProjects().first().map { it.id }
        assertThat(order).containsExactly("b", "c", "a").inOrder()
    }

    @Test
    fun upsertReplacesById_andSetDrawingRefLinksStrokes() = runTest {
        projects.upsert(project("p1", "Old", 10L, 20L).toEntity(drawingRef = null))
        assertThat(projects.findDrawingRef("p1")).isNull()

        // Metadata-only save must not wipe an existing drawing reference.
        val rows = projects.setDrawingRef("p1", "ref1", 30L)
        assertThat(rows).isEqualTo(1)
        assertThat(projects.findDrawingRef("p1")).isEqualTo("ref1")

        projects.upsert(project("p1", "Renamed", 10L, 40L).toEntity(drawingRef = "ref1"))
        val reloaded = projects.findById("p1")!!
        assertThat(reloaded.name).isEqualTo("Renamed")
        assertThat(reloaded.drawingRef).isEqualTo("ref1")
    }

    @Test
    fun deleteRemovesRowAndIsAbsentAfterwards() = runTest {
        projects.upsert(project("p1", "X", 1L, 1L).toEntity(null))
        projects.deleteById("p1")
        assertThat(projects.findById("p1")).isNull()
        // Updating a missing project's ref reports zero rows rather than inserting a partial row.
        assertThat(projects.setDrawingRef("p1", "ref", 2L)).isEqualTo(0)
    }

    @Test
    fun calibrationSingletonPersistsAndClears() = runTest {
        val sample = OverlayCalibration(
            screen = ScreenMetrics(1080, 2400, 420),
            canvas = CanvasConfiguration(CanvasBounds(0, 100, 1080, 1200)),
            palette = ColorPaletteConfiguration(listOf(ScreenPoint(10f, 20f), ScreenPoint(30f, 40f))),
            brush = BrushConfiguration(BrushTrack(ScreenPoint(50f, 60f), ScreenPoint(50f, 200f)), 0, 8),
            calibratedAtMillis = 999L,
        )
        val entity = sample.toEntity()
        calibration.upsert(entity)
        assertThat(calibration.find()?.id).isEqualTo(0)
        calibration.upsert(entity.copy(screenWidthPx = 720, screenHeightPx = 1280))
        assertThat(calibration.observe().first()?.screenWidthPx).isEqualTo(720)

        calibration.clear()
        assertThat(calibration.find()).isNull()
        assertThat(calibration.observe().first()).isNull()
    }
}
