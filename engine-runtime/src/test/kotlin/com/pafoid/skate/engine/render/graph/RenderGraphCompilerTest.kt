package com.pafoid.skate.engine.render.graph

import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.render.graph.RenderResourceIds.SCENE_COLOR
import com.pafoid.skate.engine.render.renderer.passes.BaseRenderPass
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RenderGraphCompilerTest {

    private fun decl(
        name: String,
        reads: List<String> = emptyList(),
        writes: List<String> = emptyList(),
        optional: Set<String> = emptySet(),
    ) = PassDeclaration(name, reads, optional, writes)

    private fun names(passes: List<PassDeclaration>) = RenderGraphCompiler.order(passes).order.map { passes[it].name }

    private class Pass(
        override val name: String,
        override val inputs: Set<String> = emptySet(),
        override val outputs: Set<String> = emptySet(),
        override val optionalInputs: Set<String> = emptySet(),
    ) : BaseRenderPass() {
        var prepared = 0
        var executed = 0
        override fun prepare() { prepared++ }
        override fun execute(scene: Scene) { executed++ }
    }

    @Test
    fun Order_KeepsDeclarationOrder_WhenItAgreesWithTheEdges() {
        val passes = listOf(
            decl("Shadow", writes = listOf("Shadow")),
            decl("Picking", writes = listOf("Ids")),
            decl("Geometry", listOf("Shadow"), listOf("Color", "Depth")),
            decl("Post", listOf("Color", "Depth"), listOf("Color")),
            decl("Ui", listOf("Color"), listOf("Color")),
        )
        assertEquals(listOf("Shadow", "Picking", "Geometry", "Post", "Ui"), names(passes))
        assertTrue(RenderGraphCompiler.order(passes).problems.isEmpty())
    }

    @Test
    fun Order_MovesAProducerBeforeItsReader() {
        val passes = listOf(
            decl("Geometry", listOf("Shadow"), listOf("Color")),
            decl("Post", listOf("Color"), listOf("Color")),
            decl("Shadow", writes = listOf("Shadow")),
        )
        assertEquals(listOf("Shadow", "Geometry", "Post"), names(passes))
    }

    @Test
    fun Order_AReaderOfAVersionRunsBeforeTheNextWriter() {
        // Copy reads Geometry's colour; Post then rewrites it, so Copy must not move after Post
        val passes = listOf(
            decl("Geometry", writes = listOf("Color")),
            decl("Post", listOf("Color"), listOf("Color")),
            decl("Copy", listOf("Color"), listOf("Copy")),
        )
        assertEquals(listOf("Geometry", "Post", "Copy"), names(passes), "Copy reads Post's version")

        val early = listOf(
            decl("Geometry", writes = listOf("Color")),
            decl("Copy", listOf("Color"), listOf("Copy")),
            decl("Post", listOf("Color"), listOf("Color")),
        )
        assertEquals(listOf("Geometry", "Copy", "Post"), names(early))
    }

    @Test
    fun Validate_AReadWithoutAWriter_FailsWithTheNames() {
        val problems = RenderGraphCompiler.order(listOf(decl("Post", listOf("Color"), listOf("Color2")))).problems
        assertEquals(listOf("Post reads Color, which no pass writes"), problems)
    }

    @Test
    fun Validate_OptionalReadsMayHaveNoWriter() {
        val passes = listOf(decl("Geometry", listOf("Shadow"), listOf("Color"), optional = setOf("Shadow")))
        assertTrue(RenderGraphCompiler.order(passes).problems.isEmpty())
    }

    @Test
    fun Validate_AReadModifyWriteBeforeTheFirstWriter_Fails() {
        val passes = listOf(
            decl("Post", listOf("Color"), listOf("Color")),
            decl("Geometry", writes = listOf("Color")),
        )
        val problems = RenderGraphCompiler.order(passes).problems
        assertEquals(1, problems.size)
        assertTrue(problems[0].startsWith("Post reads and writes Color") && "Geometry" in problems[0], problems[0])
    }

    @Test
    fun Validate_ASoleWriterReadingItsOwnPreviousFrame_IsFine() {
        val passes = listOf(decl("Taa", listOf("History"), listOf("History", "Color")))
        assertTrue(RenderGraphCompiler.order(passes).problems.isEmpty())
    }

    @Test
    fun Validate_ACycle_FailsAndStillOrdersEveryPass() {
        // A reads B's final output and B reads A's: each waits for the other
        val passes = listOf(decl("A", listOf("Y"), listOf("X")), decl("B", listOf("X"), listOf("Y")))
        val compiled = RenderGraphCompiler.order(passes)
        assertEquals(listOf("Cycle between A, B"), compiled.problems)
        assertEquals(listOf(0, 1), compiled.order.toList())
    }

    @Test
    fun Cull_SkipsPassesWhoseOutputsNobodyReads() {
        val passes = listOf(
            decl("Shadow", writes = listOf("Shadow")),
            decl("Unused", listOf("Color"), listOf("Debug")),
            decl("Geometry", listOf("Shadow"), listOf("Color")),
            decl("Probe"),
        )
        val order = RenderGraphCompiler.order(passes).order
        val skipped = BooleanArray(passes.size)
        RenderGraphCompiler.cull(passes, order, { true }, setOf("Color"), skipped)
        // A pass with no writes takes no part and runs
        assertEquals(listOf(false, true, false, false), skipped.toList())
    }

    @Test
    fun Cull_AnOverwriteMakesEarlierWritersUnneeded_AndADisabledReaderFreesItsProducer() {
        val passes = listOf(
            decl("Clear", writes = listOf("Color")),
            decl("Geometry", listOf("Shadow"), listOf("Color")),
            decl("Shadow", writes = listOf("Shadow")),
        )
        val order = RenderGraphCompiler.order(passes).order
        val skipped = BooleanArray(passes.size)
        RenderGraphCompiler.cull(passes, order, { true }, setOf("Color"), skipped)
        assertEquals(listOf(true, false, false), skipped.toList(), "Geometry overwrites Clear's colour")

        RenderGraphCompiler.cull(passes, order, { it != 1 }, setOf("Color"), skipped)
        // Geometry off: Clear's colour is shown, the shadows are unused
        assertEquals(listOf(false, false, true), skipped.toList())
    }

    @Test
    fun Graph_RunsInCompiledOrder_SkipsUnreadPasses_AndRevisitsWhenAPassIsDisabled() {
        val log = ArrayList<String>()
        class Logged(
            name: String,
            inputs: Set<String> = emptySet(),
            outputs: Set<String> = emptySet(),
        ) : BaseRenderPass() {
            override val name = name
            override val inputs = inputs
            override val outputs = outputs
            override fun execute(scene: Scene) { log += name }
        }
        val geometry = Logged("Geometry", setOf("Shadow"), setOf(SCENE_COLOR))
        val shadow = Logged("Shadow", outputs = setOf("Shadow"))
        val unused = Logged("Unused", setOf(SCENE_COLOR), setOf("Nobody"))
        val graph = RenderGraph { null }.apply { addPass(geometry); addPass(unused); addPass(shadow) }

        graph.execute(Scene())
        assertEquals(listOf("Shadow", "Geometry"), log)
        assertTrue(graph.isSkipped(unused))
        assertEquals(listOf(false, false, true), graph.info().passes.map { it.skipped })
        assertEquals(listOf("Shadow", "Geometry", "Unused"), graph.getAllPasses().map { it.name })

        log.clear()
        geometry.isEnabled = false
        graph.execute(Scene())
        assertEquals(emptyList<String>(), log, "Geometry off: the shadows it read are not needed")
        assertTrue(graph.isSkipped(shadow))
        assertFalse(graph.isSkipped(geometry), "disabled, not skipped")
    }

    @Test
    fun Graph_ASkippedPassIsNotPrepared_AndReadsLikeADisabledOneInTheTimings() {
        val used = Pass("Used", outputs = setOf(SCENE_COLOR))
        val unused = Pass("Unused", outputs = setOf("Nobody")).also { it.executionTimeNs = 5L }
        val graph = RenderGraph { null }.apply { addPass(used); addPass(unused) }
        graph.execute(Scene())
        assertEquals(1, used.prepared)
        assertEquals(1, used.executed)
        assertEquals(0, unused.prepared)
        assertEquals(0, unused.executed)
        val timings = PassTimings()
        graph.readTimings(timings)
        assertEquals(-1L, timings.cpuNs[1])
        assertEquals(-1L, timings.gpuNs[1])
    }

    @Test
    fun Builder_RefusesAGraphWithAMissingProducer() {
        val error = assertThrows(IllegalStateException::class.java) {
            RenderGraphBuilder().addPass(Pass("Post", setOf("Color"), setOf(SCENE_COLOR))).build()
        }
        assertTrue("Post reads Color, which no pass writes" in error.message!!, error.message)
        val ok = RenderGraphBuilder()
            .addPass(Pass("Geometry", setOf("Shadow"), setOf(SCENE_COLOR), optionalInputs = setOf("Shadow")))
            .build()
        assertTrue(ok.validate().isEmpty())
    }
}
