package com.pafoid.skate.editor.systems

import com.pafoid.skate.engine.assets.cooked.ImportCache
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.JobSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.SceneManager
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTimeoutPreemptively
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.time.Duration
import java.util.concurrent.CountDownLatch

class ProjectManagerImportCacheSweepTest {
    private val dir: File = kotlin.io.path.createTempDirectory("skate-cache-sweep").toFile()
    private val serializer = Serializer()
    private val jobs = JobSystem()
    private val sceneManager =
        SceneManager(mockk(relaxed = true), EventSystem(), serializer, mockk(relaxed = true), mockk(relaxed = true))
    private val engine = mockk<Engine>(relaxed = true).also { engine ->
        every { engine.eventSystem } returns EventSystem()
        every { engine.sceneManager } returns sceneManager
        every { engine.serializer } returns serializer
        every { engine.jobSystem } returns jobs
        every { engine.prefabsGenerator.spawnDefaultsSync() } answers { listOf(GameObject("Player")) }
        every { engine.prefabsGenerator.spawn(any(), any(), any()) } answers { GameObject("Prop") }
        every { engine.prefabsGenerator.referencesOnly() } returns engine.prefabsGenerator
    }
    private val projects = ProjectManager(engine)

    @AfterEach
    fun cleanup() {
        jobs.destroy()
        runCatching { dir.deleteRecursively() }
    }

    @Test
    fun OpenProjectFile_OverTheBudget_TrimsTheImportCacheTo80Percent() {
        assertTrue(projects.createProject("Big", dir).isSuccess)
        projects.closeProject()
        val projectDir = File(dir, "Big")
        val cache = ImportCache.shared(projectDir)
        (1..5).forEach { i -> cache.write(ImportCache.Kind.TEXTURE, "%064x".format(i), ByteArray(100)) }
        cache.flush()
        assertEquals(500, cache.sizeOnDisk)

        projects.importCacheBudget = { 400 }
        assertTrue(projects.openProjectFile(File(projectDir, "Big.skateproject")))

        val sweep = checkNotNull(projects.importCacheSweep) { "the open started no sweep" }
        runBlocking { sweep.join() }
        assertTrue(cache.sizeOnDisk <= 320, "at most 80 % of the 400-byte budget, was ${cache.sizeOnDisk}")
    }

    @Test
    fun CloseProject_WithTheSweepStillQueued_DoesNotWait_AndTheSweepDoesNothing() {
        assertTrue(projects.createProject("Busy", dir).isSuccess)
        val projectDir = File(dir, "Busy")
        val cache = ImportCache.shared(projectDir)
        cache.write(ImportCache.Kind.TEXTURE, "%064x".format(1), ByteArray(100))
        val free = CountDownLatch(1)
        repeat(maxOf(IO_THREADS, Runtime.getRuntime().availableProcessors())) { jobs.runIO { free.await() } }
        projects.importCacheBudget = { 0 }
        val sweep = projects.sweepImportCache(projectDir)

        try {
            assertTimeoutPreemptively(Duration.ofSeconds(10)) { projects.closeProject() }
            assertFalse(sweep.isCompleted, "the sweep was queued the whole time")
        } finally {
            free.countDown()
        }
        runBlocking { sweep.join() }

        assertEquals(100, cache.sizeOnDisk)
    }

    private companion object {
        const val IO_THREADS = 64
    }
}
