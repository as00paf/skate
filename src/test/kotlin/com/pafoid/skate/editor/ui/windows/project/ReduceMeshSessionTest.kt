package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.loading.StepExecutor
import com.pafoid.skate.engine.assets.simplify.MeshReduction
import com.pafoid.skate.engine.assets.simplify.ModelReduction
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * EDT-142: the Reduce mesh dialog previews, saves and generates LODs on a background thread; its state only changes
 * when the main thread drains the results.
 */
class ReduceMeshSessionTest {
    private val ui: Thread = Thread.currentThread()
    private val source = File("Models/board.obj")

    /** Background blocks run on a new thread (joined, so the test is deterministic); main blocks wait for [drain]. */
    private val executor = object : StepExecutor {
        val mainQueue = ConcurrentLinkedQueue<() -> Unit>()
        override fun background(block: () -> Unit) {
            var failure: Throwable? = null
            Thread { runCatching(block).onFailure { failure = it } }.apply { start(); join() }
            failure?.let { throw it }
        }
        override fun main(block: () -> Unit) {
            mainQueue += block
        }
    }

    private fun drain() {
        while (true) (executor.mainQueue.poll() ?: return).invoke()
    }

    private fun reduction(before: Int, after: Int) = ModelReduction(listOf(MeshReduction("m", before, after, null)), 0.01f)

    private inner class FakeOps(private val failReduce: Boolean = false) : MeshReducerOps {
        val calls = mutableListOf<String>()
        val threads = mutableListOf<Thread>()
        private fun record(call: String) {
            synchronized(this) { calls += call; threads += Thread.currentThread() }
        }
        override fun preview(source: File, ratio: Float): ModelReduction {
            record("preview $ratio")
            return reduction(1000, (1000 * ratio).toInt())
        }
        override fun reduce(source: File, target: File, ratio: Float): ModelReduction {
            record("reduce ${target.name} $ratio")
            if (failReduce) error("no meshes")
            return reduction(1000, (1000 * ratio).toInt())
        }
        override fun reducedFile(source: File, ratio: Float) = File(source.parentFile, "board_${(ratio * 100).toInt()}pct.glb")
        override fun lodFile(source: File, level: Int) = File(source.parentFile, "board_lod$level.glb")
        override val lodRatios = listOf(0.5f, 0.25f, 0.125f)
        fun allOffUi() = threads.isNotEmpty() && threads.none { it === ui }
    }

    @Test
    fun preview_RunsInTheBackground_AndLandsOnMain() {
        val ops = FakeOps()
        val session = ReduceMeshSession(source, executor, ops)

        session.requestPreview()
        assertEquals(listOf("preview 0.5"), ops.calls)
        assertTrue(ops.allOffUi(), "the preview imports the model: never on the UI thread")
        assertEquals(ReduceMeshSession.Work.PREVIEW, session.busy)
        assertNull(session.preview, "nothing lands before the main thread runs")

        drain()
        assertNull(session.busy)
        assertEquals(1000, session.preview?.originalTriangles)
        assertEquals(500, session.preview?.reducedTriangles)
        assertEquals(0.5f, session.previewRatio)
    }

    @Test
    fun preview_FollowsARatioThatMovedWhileItRan() {
        val ops = FakeOps()
        val session = ReduceMeshSession(source, executor, ops)

        session.requestPreview()
        session.ratio = 0.25f
        session.requestPreview() // busy: ignored, the running one catches up
        drain()

        assertEquals(listOf("preview 0.5", "preview 0.25"), ops.calls)
        assertEquals(0.25f, session.previewRatio)
        assertEquals(250, session.preview?.reducedTriangles)
        assertNull(session.busy)
    }

    @Test
    fun save_WritesTheReducedFileInTheBackground_ThenRefreshes() {
        val ops = FakeOps()
        val written = mutableListOf<File>()
        val session = ReduceMeshSession(source, executor, ops) { written += it }
        session.ratio = 0.3f

        session.save()
        assertFalse(session.canWrite, "Save and Generate LODs grey out while it runs")
        assertEquals(listOf("reduce board_30pct.glb 0.3"), ops.calls)
        assertTrue(ops.allOffUi())
        assertTrue(written.isEmpty(), "the Project window refreshes on the main thread")

        drain()
        val saved = session.outcome as ReduceMeshSession.Outcome.Saved
        assertEquals("board_30pct.glb", saved.file.name)
        assertEquals(listOf("board_30pct.glb"), written.map { it.name })
        assertTrue(session.canWrite)
        // No preview had run for 0.3 yet: the dialog catches up so the numbers match the slider.
        assertEquals("preview 0.3", ops.calls.last())
    }

    @Test
    fun generateLods_WritesEachLevelInTheBackground_WithProgress() {
        val ops = FakeOps()
        val written = mutableListOf<File>()
        val session = ReduceMeshSession(source, executor, ops) { written += it }

        session.generateLods()
        assertEquals(ReduceMeshSession.Work.LODS, session.busy)
        assertEquals(listOf("reduce board_lod1.glb 0.5", "reduce board_lod2.glb 0.25", "reduce board_lod3.glb 0.125"), ops.calls)
        assertTrue(ops.allOffUi())
        assertEquals(0f, session.progress)

        val progress = mutableListOf<Float>()
        while (true) {
            val block = executor.mainQueue.poll() ?: break
            block()
            progress += session.progress
        }
        assertEquals(listOf(1f / 3, 2f / 3, 1f), progress.take(3))
        val lods = session.outcome as ReduceMeshSession.Outcome.LodsWritten
        assertEquals(listOf("board_lod1.glb", "board_lod2.glb", "board_lod3.glb"), lods.files.map { it.first.name })
        assertEquals(lods.files.map { it.first }, written)
        assertNull(session.busy)
    }

    @Test
    fun aFailedReduction_IsShown_AndNothingRefreshes() {
        val ops = FakeOps(failReduce = true)
        val written = mutableListOf<File>()
        val session = ReduceMeshSession(source, executor, ops) { written += it }

        session.save()
        drain()
        assertEquals(ReduceMeshSession.Outcome.Failed("no meshes"), session.outcome)

        session.generateLods()
        drain()
        assertEquals(ReduceMeshSession.Outcome.Failed("no meshes"), session.outcome)
        assertTrue(written.isEmpty())
        assertTrue(session.canWrite)
    }

    @Test
    fun ratio_StaysInRange() {
        val session = ReduceMeshSession(source, executor, FakeOps())
        session.ratio = 0f
        assertEquals(ReduceMeshSession.MIN_RATIO, session.ratio)
        session.ratio = 2f
        assertEquals(1f, session.ratio)
    }
}
