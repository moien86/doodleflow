package com.doodleflow.core.data.repository

import android.content.Context
import com.doodleflow.core.data.remote.ServerClient
import com.doodleflow.core.data.support.IoDispatcher
import com.doodleflow.core.domain.access.ServerConfig
import com.doodleflow.core.domain.repository.TemplateRepository
import com.doodleflow.core.model.DrawingPath
import com.doodleflow.core.model.DrawingPoint
import com.doodleflow.core.model.DrawingTemplate
import com.doodleflow.core.model.ProcessedDrawing
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.io.Reader
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The catalogue the server published last, or the bundled one while there is none. Kept in memory; a newer one
 * shows up the next time a screen loads the templates.
 */
@Singleton
class TemplateRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val config: ServerConfig,
    @IoDispatcher private val io: CoroutineDispatcher,
) : TemplateRepository {
    private val mutex = Mutex()
    private var cached: List<DrawingTemplate>? = null
    private val downloaded = File(context.filesDir, "catalogue/templates.txt")
    private val etagFile = File(context.filesDir, "catalogue/etag.txt")

    override suspend fun getTemplates(): List<DrawingTemplate> = mutex.withLock {
        cached ?: withContext(io) { readDownloaded() ?: readBundled() }.also { cached = it }
    }

    override suspend fun getTemplate(templateId: String): DrawingTemplate? =
        getTemplates().firstOrNull { it.id == templateId }

    /** Fetches the published catalogue if it changed. Keeps the old one when the new one is unusable. */
    internal suspend fun refresh(client: ServerClient) {
        val etag = if (downloaded.exists() && etagFile.exists()) etagFile.readText() else null
        val catalogue = client.templates(etag) ?: return
        val templates = TemplateCatalogParser.parse(catalogue.text.reader())
        if (templates.isEmpty()) throw IOException("the published catalogue has no usable templates")
        mutex.withLock {
            downloaded.parentFile?.mkdirs()
            etagFile.delete()
            val partial = File(downloaded.path + ".tmp")
            partial.writeText(catalogue.text)
            if (!partial.renameTo(downloaded)) throw IOException("cannot store the catalogue")
            catalogue.etag?.let(etagFile::writeText)
            cached = templates
        }
    }

    private fun readDownloaded(): List<DrawingTemplate>? {
        if (config.url.isEmpty() || !downloaded.exists()) return null
        return downloaded.reader().use(TemplateCatalogParser::parse).ifEmpty { null }
    }

    private fun readBundled() = context.assets.open("templates.txt").reader().use(TemplateCatalogParser::parse)
}

/**
 * The format is described at the top of `assets/templates.txt`. Leaves out templates it does not understand, such as
 * one in a category that only a newer app knows.
 */
internal object TemplateCatalogParser {
    private const val COORDINATE_SCALE = 2000f

    fun parse(reader: Reader): List<DrawingTemplate> {
        val templates = ArrayList<DrawingTemplate>()
        var header: String? = null
        val strokes = ArrayList<String>()

        fun finish() {
            header?.let { templateOf(it, strokes) }?.let(templates::add)
            strokes.clear()
        }

        reader.forEachLine { line ->
            when {
                line.isBlank() || line.startsWith("#") -> Unit
                line.startsWith("T|") -> {
                    finish()
                    header = line
                }
                else -> strokes += line
            }
        }
        finish()
        return templates
    }

    private fun templateOf(header: String, strokes: List<String>): DrawingTemplate? = try {
        val (_, id, name, category, complexity, premium, aspectRatio) = header.split('|')
        DrawingTemplate(
            id = id,
            name = name,
            category = enumValueOf(category),
            complexity = enumValueOf(complexity),
            drawing = ProcessedDrawing(strokes.map(::parseStroke), aspectRatio.toFloat()),
            isPremium = premium == "1",
        )
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: IndexOutOfBoundsException) {
        null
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
