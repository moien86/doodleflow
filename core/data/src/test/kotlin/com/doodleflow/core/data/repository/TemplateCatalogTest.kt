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
    fun `nothing in the shipped catalogue is skipped`() {
        assertThat(templates).hasSize(File("src/main/assets/templates.txt").readLines().count { it.startsWith("T|") })
    }

    @Test
    fun `templates this version does not understand are left out`() {
        val catalogue = """
            T|a|A|LOVE|SIMPLE|0|1.0
            0 1 0,0 2000,2000
            T|b|B|SPACESHIPS|SIMPLE|0|1.0
            0 1 0,0 2000,2000
            T|c|C|LOVE|SIMPLE|0|1.0
            0 1 0,0 9999,x
            T|d|D
            T|e|E|LOVE|SIMPLE|0|1.0
            0 1 0,0 2000,2000
        """.trimIndent()
        assertThat(TemplateCatalogParser.parse(catalogue.reader()).map { it.id }).containsExactly("a", "e").inOrder()
    }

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
