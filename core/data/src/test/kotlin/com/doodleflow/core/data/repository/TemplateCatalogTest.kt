package com.doodleflow.core.data.repository

import com.doodleflow.core.model.DrawingCategory
import com.doodleflow.core.model.InkColor
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.io.File
import org.junit.Test

/** Validates the shipped catalogue itself, so a bad edit to the asset fails the build. */
class TemplateCatalogTest {
    private val templates = File("src/main/assets/templates.txt").reader().use(TemplateCatalogParser::parse)

    @Test
    fun `every category has something to show`() {
        assertThat(templates.map { it.category }.toSet()).containsExactlyElementsIn(DrawingCategory.entries)
    }

    @Test
    fun `ids are unique and strokes only use known tools`() {
        assertThat(templates.map { it.id }).containsNoDuplicates()
        for (template in templates) for (path in template.drawing.paths) {
            assertWithMessage(template.id).that(path.colorIndex).isIn(InkColor.entries.indices)
            assertWithMessage(template.id).that(path.brushSizeIndex).isIn(0..3)
        }
    }
}
