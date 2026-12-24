package com.pafoid.skate.editor.ui.windows.rendergraph

import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.keyStrings
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.render.graph.RenderGraph
import com.pafoid.skate.engine.render.renderer.passes.BaseRenderPass
import imgui.ImGui
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

class RenderGraphWindowRenderTest {

    @JvmField
    @RegisterExtension
    val imGuiContext = ImGuiTestHarness.PerTest(theme = "dark")

    private class FakePass(
        override val name: String,
        override val inputs: Set<String> = emptySet(),
        override val outputs: Set<String> = emptySet(),
    ) : BaseRenderPass()

    private val requested = mutableListOf<String>()
    private val screen = FakePass("Screen", outputs = setOf("Image"))
    private val mask = FakePass("Mask", outputs = setOf("MaskTexture"))
    private val maskReader = FakePass("MaskReader", inputs = setOf("MaskTexture", "Image"), outputs = setOf("Image"))

    @BeforeEach
    fun setUp() = mockkObject(MImGui)

    @AfterEach
    fun tearDown() = unmockkObject(MImGui)

    private fun draw(vararg passes: BaseRenderPass): RenderGraph {
        val graph = RenderGraph(outputs = setOf("Image"), device = { null })
        passes.forEach(graph::addPass)
        val engine = mockk<Engine>(relaxed = true) {
            every { stringManager } returns keyStrings(requested)
            every { renderer.renderGraph } returns graph
        }
        val window = RenderGraphWindow(engine)
        repeat(2) {
            ImGuiTestHarness.frame {
                ImGui.setNextWindowPos(20f, 20f)
                ImGui.setNextWindowSize(1500f, 700f)
                window.imgui()
            }
        }
        return graph
    }

    @Test
    fun RenderGraphWindow_ShowsAPassTheGraphSkips() {
        maskReader.isEnabled = false

        val graph = draw(screen, mask, maskReader)

        assertEquals(listOf("Mask"), graph.info().passes.filter { it.skipped }.map { it.id })
        assertFalse(graph.info().passes.first { it.id == "Mask" }.runs)
        assertTrue("lbl.render_graph.skipped" in requested)
        assertFalse("lbl.render_graph.problems" in requested)
    }

    @Test
    fun RenderGraphWindow_ShowsNothingSkippedWhenEveryPassIsNeeded() {
        draw(screen, mask, maskReader)

        assertFalse("lbl.render_graph.skipped" in requested)
    }

    @Test
    fun RenderGraphWindow_ListsTheValidationProblems() {
        val graph = draw(screen, maskReader)

        val problem = graph.info().problems.single()
        assertTrue("MaskReader" in problem, problem)
        assertTrue("lbl.render_graph.problems" in requested)
        verify { MImGui.wrappedText(problem) }
    }
}
