package com.doodleflow.feature.creations

import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.DrawingProject
import com.doodleflow.core.model.DrawingStyle
import com.doodleflow.core.model.ProjectSource
import kotlin.test.assertEquals
import org.junit.Test

class CreationsQueryTest {
    private val now = 100 * CreationsQuery.RECENT_MILLIS

    private fun project(name: String, ageMillis: Long, favorite: Boolean = false) = DrawingProject(
        id = name,
        name = name,
        source = ProjectSource.Template("t"),
        style = DrawingStyle.SKETCH,
        complexity = DrawingComplexity.SIMPLE,
        createdAtMillis = now - ageMillis,
        isFavorite = favorite,
    )

    private val projects = listOf(
        project("zebra", 0),
        project("Apple", CreationsQuery.RECENT_MILLIS, favorite = true),
        project("lion", 10),
    )

    private fun names(query: CreationsQuery) = query.apply(projects, now).map { it.name }

    @Test
    fun filters() {
        assertEquals(listOf("zebra", "lion", "Apple"), names(CreationsQuery()))
        assertEquals(listOf("zebra", "lion"), names(CreationsQuery(CreationFilter.RECENT)))
        assertEquals(listOf("Apple"), names(CreationsQuery(CreationFilter.FAVORITES)))
    }

    @Test
    fun sorts() {
        assertEquals(listOf("Apple", "lion", "zebra"), names(CreationsQuery(sort = CreationSort.OLDEST)))
        assertEquals(listOf("Apple", "lion", "zebra"), names(CreationsQuery(sort = CreationSort.NAME)))
    }

    @Test
    fun searchIgnoresCaseAndSurroundingSpaces() {
        assertEquals(listOf("Apple"), names(CreationsQuery(text = " app ")))
    }

    @Test
    fun exportedFileNamesAreSafe() {
        assertEquals("My cat 2.png", DrawingExporter.fileName("My: cat/ 2"))
        assertEquals("drawing.png", DrawingExporter.fileName("///"))
    }
}
