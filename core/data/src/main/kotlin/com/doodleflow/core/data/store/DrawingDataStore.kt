package com.doodleflow.core.data.store

import com.doodleflow.core.model.DrawingPath
import com.doodleflow.core.model.DrawingPoint
import com.doodleflow.core.model.ProcessedDrawing
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * Storage for large stroke payloads ([ProcessedDrawing]), kept deliberately OUT of database rows. The
 * database only stores the reference string returned by [write]; the bytes live on disk. Reads of a missing
 * or corrupt file return null, so a broken blob degrades
 * to "no drawing" instead of crashing a library listing.
 */
interface DrawingDataStore {
    /** Persist [drawing] for [key] and return the reference to store in the database row. Idempotent per key. */
    suspend fun write(key: String, drawing: ProcessedDrawing): String

    /** Load the drawing behind [ref], or null when the file is absent or unreadable. */
    suspend fun read(ref: String): ProcessedDrawing?

    /** Delete the file behind [ref]. Safe to call with a null/unknown reference. */
    suspend fun delete(ref: String)

    suspend fun deleteAll()

    suspend fun sizeBytes(): Long
}

/**
 * Compact, versioned text codec for [ProcessedDrawing]. Coordinates are normalised 0..1 floats, so they are
 * stored as raw IEEE-754 bits to round-trip exactly — critical for tests that assert a saved drawing equals
 * a loaded one. No external serialisation dependency is introduced.
 *
 * Layout: `DFD1` magic (`DFB1` for black-and-white drawings), aspect-ratio bits, path count, then per path a header
 * (`colorIndex brushSizeIndex pointCount`) followed by one `xBits yBits` line per point.
 */
object ProcessedDrawingCodec {
    private const val MAGIC = "DFD1"
    private const val MAGIC_BLACK_AND_WHITE = "DFB1"

    fun encode(drawing: ProcessedDrawing): String = buildString {
        append(if (drawing.isBlackAndWhite) MAGIC_BLACK_AND_WHITE else MAGIC).append('\n')
        append(drawing.aspectRatio.toRawBits()).append('\n')
        append(drawing.paths.size).append('\n')
        for (path in drawing.paths) {
            append(path.colorIndex).append(' ').append(path.brushSizeIndex).append(' ').append(path.points.size).append('\n')
            for (point in path.points) {
                append(point.x.toRawBits()).append(' ').append(point.y.toRawBits()).append('\n')
            }
        }
    }

    fun decode(raw: String): ProcessedDrawing {
        val lines = raw.split('\n')
        var i = 0
        val magic = lines.getOrNull(i++)
        check(magic == MAGIC || magic == MAGIC_BLACK_AND_WHITE) { "unsupported drawing format" }
        val aspectRatio = Float.fromBits(lines[i++].trim().toInt())
        val pathCount = lines[i++].trim().toInt()
        val paths = ArrayList<DrawingPath>(pathCount)
        repeat(pathCount) {
            val header = lines[i++].trim().split(' ')
            val colorIndex = header[0].toInt()
            val brushSizeIndex = header[1].toInt()
            val pointCount = header[2].toInt()
            val points = ArrayList<DrawingPoint>(pointCount)
            repeat(pointCount) {
                val xy = lines[i++].trim().split(' ')
                points.add(DrawingPoint(Float.fromBits(xy[0].toInt()), Float.fromBits(xy[1].toInt())))
            }
            paths.add(DrawingPath(points, colorIndex, brushSizeIndex))
        }
        return ProcessedDrawing(paths, aspectRatio, isBlackAndWhite = magic == MAGIC_BLACK_AND_WHITE)
    }
}

/**
 * [DrawingDataStore] that keeps one file per key under [directory]. The reference is a Base64-URL of the key
 * (filesystem-safe and collision-free), so a project or template id never has to be sanitised ad hoc.
 *
 * Writes go to a `.tmp` sibling then rename over the target, so a reader never observes a half-written file;
 * combined with the repository writing the file *before* recording the reference, a stored reference always
 * resolves to a complete file. All IO is confined to [ioDispatcher], keeping the caller thread free.
 */
class FileDrawingDataStore(
    private val directory: File,
    private val ioDispatcher: CoroutineDispatcher,
) : DrawingDataStore {

    private fun fileFor(ref: String): File = File(directory, ref)

    override suspend fun write(key: String, drawing: ProcessedDrawing): String = withContext(ioDispatcher) {
        directory.mkdirs()
        val ref = encodeName(key)
        val target = fileFor(ref)
        val temp = File(directory, "$ref.tmp")
        temp.writeText(ProcessedDrawingCodec.encode(drawing))
        if (target.exists()) target.delete()
        if (!temp.renameTo(target)) {
            // Some filesystems refuse rename-over-existing; fall back to a direct write.
            target.writeText(ProcessedDrawingCodec.encode(drawing))
            temp.delete()
        }
        ref
    }

    override suspend fun read(ref: String): ProcessedDrawing? = withContext(ioDispatcher) {
        val file = fileFor(ref)
        if (!file.exists()) return@withContext null
        runCatching { ProcessedDrawingCodec.decode(file.readText()) }.getOrNull()
    }

    override suspend fun delete(ref: String) = withContext(ioDispatcher) {
        fileFor(ref).takeIf { it.exists() }?.delete()
        Unit
    }

    override suspend fun deleteAll() = withContext(ioDispatcher) {
        directory.listFiles()?.forEach { it.delete() }
        Unit
    }

    override suspend fun sizeBytes(): Long = withContext(ioDispatcher) {
        directory.listFiles()?.sumOf { it.length() } ?: 0L
    }

    private fun encodeName(key: String): String =
        java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(key.toByteArray(Charsets.UTF_8)) + ".dfd"
}
