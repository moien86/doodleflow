package com.doodleflow.core.data.repository

import android.content.Context
import com.doodleflow.core.data.support.IoDispatcher
import com.doodleflow.core.domain.repository.TemplateRepository
import com.doodleflow.core.model.DrawingPath
import com.doodleflow.core.model.DrawingPoint
import com.doodleflow.core.model.DrawingTemplate
import com.doodleflow.core.model.ProcessedDrawing
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.Reader
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Reads the bundled catalogue once and keeps it in memory; it is small and never changes at runtime. */
@Singleton
class AssetTemplateRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) : TemplateRepository {
    private val mutex = Mutex()
    private var cached: List<DrawingTemplate>? = null

    override suspend fun getTemplates(): List<DrawingTemplate> = mutex.withLock {
        cached ?: withContext(io) { context.assets.open(FILE).reader().use(TemplateCatalogParser::parse) }
            .also { cached = it }
    }

    override suspend fun getTemplate(templateId: String): DrawingTemplate? =
        getTemplates().firstOrNull { it.id == templateId }

    private companion object {
        const val FILE = "templates.txt"
    }
}

/** The format is described at the top of `assets/templates.txt`. */
internal object TemplateCatalogParser {
    private const val COORDINATE_SCALE = 2000f

    fun parse(reader: Reader): List<DrawingTemplate> {
        val templates = ArrayList<DrawingTemplate>()
        var header: List<String>? = null
        val paths = ArrayList<DrawingPath>()

        fun finish() {
            val (_, id, name, category, complexity, premium, aspectRatio) = header ?: return
            templates += DrawingTemplate(
                id = id,
                name = name,
                category = enumValueOf(category),
                complexity = enumValueOf(complexity),
                drawing = ProcessedDrawing(paths.toList(), aspectRatio.toFloat()),
                isPremium = premium == "1",
            )
            paths.clear()
        }

        reader.forEachLine { line ->
            when {
                line.isBlank() || line.startsWith("#") -> Unit
                line.startsWith("T|") -> {
                    finish()
                    header = line.split('|')
                }
                else -> paths += parseStroke(line)
            }
        }
        finish()
        return templates
    }

    private fun parseStroke(line: String): DrawingPath {
        val parts = line.split(' ')
        return DrawingPath(
            points = parts.drop(2).map { point ->
                val (x, y) = point.split(',')
                DrawingPoint(x.toInt() / COORDINATE_SCALE, y.toInt() / COORDINATE_SCALE)
            },
            colorIndex = parts[0].toInt(),
            brushSizeIndex = parts[1].toInt(),
        )
    }

    private operator fun List<String>.component6() = this[5]
    private operator fun List<String>.component7() = this[6]
}
