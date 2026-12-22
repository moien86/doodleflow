package com.doodleflow.engine.image

import com.doodleflow.core.model.DrawingPath
import com.doodleflow.core.model.DrawingPoint
import com.doodleflow.core.model.DrawingStyle
import com.doodleflow.core.model.ProcessedDrawing
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TemplateStylerTest {
    private val template = ProcessedDrawing(
        List(10) { DrawingPath(listOf(DrawingPoint(0f, it / 10f), DrawingPoint(1f, it / 10f)), colorIndex = it % 3, brushSizeIndex = 3) },
        aspectRatio = 1f,
    )

    @Test
    fun `line art at full detail is the template itself`() {
        assertThat(TemplateStyler.style(template, DrawingStyle.LINE_ART, 1f)).isEqualTo(template)
    }

    @Test
    fun `less detail keeps the most significant strokes`() {
        assertThat(TemplateStyler.style(template, DrawingStyle.LINE_ART, 0.35f).paths).isEqualTo(template.paths.take(4))
        assertThat(TemplateStyler.style(template, DrawingStyle.LINE_ART, 0f).pathCount).isEqualTo(1)
    }

    @Test
    fun `styles keep colours and stay inside the drawing`() {
        for (style in DrawingStyle.entries) {
            val styled = TemplateStyler.style(template, style, 1f)
            assertThat(styled.paths.take(10).map { it.colorIndex }).isEqualTo(template.paths.map { it.colorIndex })
            assertThat(styled.paths.maxOf { it.brushSizeIndex }).isAtMost(3)
        }
    }
}
