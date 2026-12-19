package com.doodleflow.core.database.mapper

import com.doodleflow.core.database.entity.ProjectEntity
import com.doodleflow.core.database.entity.TemplateEntity
import com.doodleflow.core.database.entity.TokenLedgerEntity
import com.doodleflow.core.database.entity.TokenReservationEntity
import com.doodleflow.core.model.BrushConfiguration
import com.doodleflow.core.model.BrushTrack
import com.doodleflow.core.model.CanvasBounds
import com.doodleflow.core.model.CanvasConfiguration
import com.doodleflow.core.model.ColorPaletteConfiguration
import com.doodleflow.core.model.DrawingCategory
import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.DrawingProject
import com.doodleflow.core.model.DrawingStyle
import com.doodleflow.core.model.DrawingTemplate
import com.doodleflow.core.model.OverlayCalibration
import com.doodleflow.core.model.ProjectSource
import com.doodleflow.core.model.ReservationState
import com.doodleflow.core.model.ScreenMetrics
import com.doodleflow.core.model.ScreenPoint
import com.doodleflow.core.model.TokenReservation
import com.doodleflow.core.model.TokenTransaction
import com.doodleflow.core.model.TokenTransactionType
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Explicit entity <-> domain mapping tests. These are pure functions with no Room runtime, so they are
 * ordinary JVM unit tests. The key property asserted is round-trip fidelity: a domain value written to a row
 * and read back must be equal, with no duplicate or lossy source of truth.
 */
class MapperTest {

    @Test
    fun templateRoundTripPreservesDomainFields() {
        val template = DrawingTemplate(
            id = "t1",
            name = "Sunset",
            category = DrawingCategory.ROMANTIC,
            style = DrawingStyle.LINE_ART,
            complexity = DrawingComplexity.MEDIUM,
            thumbnailUri = "android.resource://app/drawable/sunset",
            isPremium = true,
        )
        val entity = template.toEntity(drawingDataRef = "ref1", metadata = "{tags:[a]}", sortOrder = 4)
        assertThat(entity.toDomain()).isEqualTo(template)
        assertThat(entity.category).isEqualTo("ROMANTIC")
        assertThat(entity.drawingDataRef).isEqualTo("ref1")
    }

    @Test
    fun projectRoundTripPreservesSealedSource() {
        val fromTemplate = DrawingProject("p1", "A", ProjectSource.Template("t9"), DrawingStyle.SKETCH, DrawingComplexity.SIMPLE, 10L, 20L)
        assertThat(fromTemplate.toEntity(drawingRef = null).toDomain()).isEqualTo(fromTemplate)

        val fromImage = DrawingProject("p2", "B", ProjectSource.Image("content://img/1"), DrawingStyle.CARTOON, DrawingComplexity.HIGH_DETAIL, 10L, 20L)
        val entity = fromImage.toEntity(drawingRef = "ref2")
        assertThat(entity.sourceType).isEqualTo(ProjectEntity.SOURCE_TYPE_IMAGE)
        assertThat(entity.drawingRef).isEqualTo("ref2")
        assertThat(entity.toDomain()).isEqualTo(fromImage)
    }

    @Test
    fun tokenLedgerAndReservationRoundTrip() {
        val txn = TokenTransaction("l1", "ref", TokenTransactionType.RESERVE, -5, 100L)
        assertThat(txn.toEntity().toDomain()).isEqualTo(txn)

        val reservation = TokenReservation("r1", "ref", 5, ReservationState.PENDING, 100L, 200L)
        assertThat(reservation.toEntity().toDomain()).isEqualTo(reservation)
    }

    @Test
    fun calibrationRoundTripPreservesGeometryAndPaletteOrder() {
        val calibration = OverlayCalibration(
            screen = ScreenMetrics(1080, 2400, 420),
            canvas = CanvasConfiguration(CanvasBounds(10, 20, 900, 1200)),
            palette = ColorPaletteConfiguration(listOf(ScreenPoint(50f, 60f), ScreenPoint(70f, 80f), ScreenPoint(90f, 100f))),
            brush = BrushConfiguration(BrushTrack(ScreenPoint(100f, 200f), ScreenPoint(300f, 200f)), 1, 10),
            calibratedAtMillis = 5_000L,
        )
        val entity = calibration.toEntity()
        // Palette order is the colour contract and must survive the converter-backed round trip.
        assertThat(entity.palettePoints.map { it.xPx }).containsExactly(50f, 70f, 90f).inOrder()
        assertThat(entity.toDomain()).isEqualTo(calibration)
    }

    @Test
    fun unknownEnumValueFailsFastRatherThanGuessing() {
        val badLedger = TokenLedgerEntity("x", "ref", "NOT_A_TYPE", 5, 1L)
        val threw = runCatching { badLedger.toDomain() }.isFailure
        assertThat(threw).isTrue()
    }
}
