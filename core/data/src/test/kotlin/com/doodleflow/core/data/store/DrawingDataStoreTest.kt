package com.doodleflow.core.data.store

import com.doodleflow.core.model.DrawingPath
import com.doodleflow.core.model.DrawingPoint
import com.doodleflow.core.model.ProcessedDrawing
import com.google.common.truth.Truth.assertThat
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test

/** Pure-codec round-trip: floats are stored as raw bits so a save/load must be bit-exact. */
class ProcessedDrawingCodecTest {
    private val drawing = ProcessedDrawing(
        paths = listOf(
            DrawingPath(listOf(DrawingPoint(0f, 0f), DrawingPoint(0.5f, 0.25f), DrawingPoint(1f, 1f)), colorIndex = 2, brushSizeIndex = 7),
            DrawingPath(listOf(DrawingPoint(0.1f, 0.9f), DrawingPoint(0.2f, 0.8f)), colorIndex = 0, brushSizeIndex = 0),
        ),
        aspectRatio = 1.7777f,
    )

    @Test
    fun `encode then decode is lossless`() {
        val decoded = ProcessedDrawingCodec.decode(ProcessedDrawingCodec.encode(drawing))
        assertThat(decoded).isEqualTo(drawing)
    }

    @Test
    fun `black and white is remembered`() {
        val drawing = ProcessedDrawing(listOf(drawing.paths[1]), 1f, isBlackAndWhite = true)
        assertThat(ProcessedDrawingCodec.decode(ProcessedDrawingCodec.encode(drawing))).isEqualTo(drawing)
    }

    @Test
    fun `rejects a payload with the wrong magic`() {
        val bad = drawing.let { "DFD0\n0\n1\n0 0 2\n0 0\n0 0\n" }
        runCatching { ProcessedDrawingCodec.decode(bad) }.onSuccess {
            throw AssertionError("expected decode of bad magic to fail")
        }
    }
}

/** File store round-trip and lifecycle, using a real temp directory on the JVM (no Android required). */
class FileDrawingDataStoreTest {
    private val dir: File = Files.createTempDirectory("dfd-store").toFile()
    private val store = FileDrawingDataStore(dir, UnconfinedTestDispatcher())

    @After
    fun tearDown() {
        dir.walkBottomUp().forEach { it.delete() }
    }

    private val drawing = ProcessedDrawing(
        paths = listOf(DrawingPath(listOf(DrawingPoint(0.25f, 0.5f), DrawingPoint(0.75f, 0.5f)), 1, 3)),
        aspectRatio = 1.5f,
    )

    @Test
    fun `write returns a reference that reads back the same drawing`() = runTest {
        val ref = store.write("project-42", drawing)
        assertThat(store.read(ref)).isEqualTo(drawing)
    }

    @Test
    fun `writing the same key twice is idempotent and overwrites`() = runTest {
        val refA = store.write("project-42", drawing)
        val updated = drawing.copy(aspectRatio = 2.0f)
        val refB = store.write("project-42", updated)
        assertThat(refA).isEqualTo(refB)
        assertThat(store.read(refB)).isEqualTo(updated)
    }

    @Test
    fun `read of an unknown reference is null`() = runTest {
        assertThat(store.read("does-not-exist.dfd")).isNull()
    }

    @Test
    fun `delete removes the blob so later reads return null`() = runTest {
        val ref = store.write("project-7", drawing)
        store.delete(ref)
        assertThat(store.read(ref)).isNull()
    }

    @Test
    fun `keys are encoded to filesystem-safe references with no collisions for distinct ids`() = runTest {
        val refSlash = store.write("a/b", drawing)
        val refColon = store.write("a:b", drawing)
        assertThat(refSlash).isNotEqualTo(refColon)
        assertThat(store.read(refSlash)).isEqualTo(drawing)
        assertThat(store.read(refColon)).isEqualTo(drawing)
    }

    @Test
    fun `size counts every drawing and deleteAll clears them`() = runTest {
        assertThat(store.sizeBytes()).isEqualTo(0)
        store.write("a", drawing)
        val one = store.sizeBytes()
        store.write("b", drawing)
        assertThat(store.sizeBytes()).isEqualTo(one * 2)
        store.deleteAll()
        assertThat(store.sizeBytes()).isEqualTo(0)
    }
}
