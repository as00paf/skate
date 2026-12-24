package com.pafoid.skate.editor.project

import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.utils.Hashing
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class SharedEngineDefaultsTest {
    private val dir: File = kotlin.io.path.createTempDirectory("skate-shared-defaults").toFile()
    private val engine = File(dir, "engine").also { it.mkdirs() }

    @AfterEach
    fun cleanup() {
        runCatching { dir.deleteRecursively() }
    }

    private fun source(name: String, text: String) = File(engine, name).also { it.writeText(text) }

    @Test
    fun Transfer_WritesTheSourcesBytes_AndReturnsItsSha256() {
        val source = source("a.txt", "engine bytes")
        val target = File(dir, "P/Assets/a.txt")

        val sha = SharedEngineDefaults.transfer(source, target)

        assertArrayEquals(source.readBytes(), target.readBytes())
        assertEquals(Hashing.sha256(source), sha)
    }

    @Test
    fun Transfer_CopiesEachEngineFileOnce_ForAnyNumberOfProjects() {
        val source = source("b.txt", "shared")
        val before = SharedEngineDefaults.engineCopies

        repeat(3) { SharedEngineDefaults.transfer(source, File(dir, "P$it/b.txt")) }

        assertEquals(before + 1, SharedEngineDefaults.engineCopies)
        repeat(3) { assertEquals("shared", File(dir, "P$it/b.txt").readText()) }
    }

    @Test
    fun Transfer_AfterAProjectCopyIsWrittenInPlace_TheNextProjectGetsTheEnginesBytes() {
        val source = source("c.txt", "original")
        val first = File(dir, "P1/c.txt")
        SharedEngineDefaults.transfer(source, first)
        first.writeText("changed by a test, a different length")
        val before = SharedEngineDefaults.engineCopies

        val second = File(dir, "P2/c.txt")
        val sha = SharedEngineDefaults.transfer(source, second)

        assertEquals("original", second.readText())
        assertEquals(Hashing.sha256(source), sha)
        assertEquals(before + 1, SharedEngineDefaults.engineCopies, "the changed cache entry is copied again")
    }

    @Test
    fun Copier_CopiesTheCatalogWithTheEnginesHashes_AsTheDefaultCopierDoes() {
        val project = File(dir, "Project").also { it.mkdirs() }

        val report = SharedEngineDefaults.copier().copyEngineDefaults(project, copyAll = true).getOrThrow()

        assertEquals(EngineDefaults.CATALOG.size, report.copied.size)
        for (copy in report.copied) {
            val recordedHash = AssetMeta.read(copy).orFail().settings[EngineDefaults.META_SHA256]
            assertEquals(Hashing.sha256(copy), recordedHash, copy.path)
        }
        assertTrue(report.copied.all { it.isFile })
    }
}
