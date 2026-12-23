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

/** Room queries against a real in-memory SQLite database. */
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
        projects.insert(original.toEntity(drawingRef = "ref1"))
        assertThat(projects.observeProject("p1").first()?.toDomain()).isEqualTo(original)
        assertThat(projects.findDrawingRef("p1")).isEqualTo("ref1")
    }

    @Test
    fun projectsAreListedNewestFirst() = runTest {
        for ((id, created) in listOf("a" to 1L, "b" to 9L, "c" to 5L)) {
            projects.insert(project(id, id, created, created).toEntity("ref-$id"))
        }
        assertThat(projects.observeProjects().first().map { it.id }).containsExactly("b", "c", "a").inOrder()
    }

    @Test
    fun renameAndFavoriteChangeOnlyTheirColumn() = runTest {
        val original = project("p1", "Old", 10L, 20L)
        projects.insert(original.toEntity("ref1"))
        projects.rename("p1", "New", 30L)
        projects.setFavorite("p1", true)
        assertThat(projects.observeProject("p1").first()?.toDomain())
            .isEqualTo(original.copy(name = "New", updatedAtMillis = 30L, isFavorite = true))
    }

    @Test
    fun deletedProjectsAreGone() = runTest {
        projects.insert(project("p1", "X", 1L, 1L).toEntity("r1"))
        projects.insert(project("p2", "Y", 1L, 1L).toEntity("r2"))
        projects.deleteById("p1")
        assertThat(projects.observeProjects().first().map { it.id }).containsExactly("p2")
        projects.deleteAll()
        assertThat(projects.observeProjects().first()).isEmpty()
    }

    @Test
    fun calibrationSingletonPersistsAndClears() = runTest {
        val sample = OverlayCalibration(
            screen = ScreenMetrics(1080, 2400, 420),
            canvas = CanvasBounds(0, 100, 1080, 1200),
            palette = ColorPaletteConfiguration(listOf(ScreenPoint(10f, 20f), ScreenPoint(30f, 40f))),
            brush = BrushConfiguration(BrushTrack(ScreenPoint(50f, 60f), ScreenPoint(50f, 200f))),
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
