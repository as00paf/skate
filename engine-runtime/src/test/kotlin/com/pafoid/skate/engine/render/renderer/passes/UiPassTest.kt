package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.render.RenderPasses
import com.pafoid.skate.engine.render.graph.RenderGraph
import com.pafoid.skate.engine.render.renderer.Renderer2D
import com.pafoid.skate.engine.render.ui.UiDrawList
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class UiPassTest {

    private val events = mutableListOf<String>()
    private val drawList = UiDrawList()
    private val batchShader = mockk<Shader>(relaxed = true)
    private val renderer2D = mockk<Renderer2D>(relaxed = true).also { r ->
        every { r.ui } returns drawList
        every { r.bindShader(any()) } answers { events += "bindShader" }
        every { r.renderUi(any(), any()) } answers { events += "renderUi ${arg<Int>(0)}x${arg<Int>(1)}" }
    }

    private fun pass() = UiPass(
        renderer2D = renderer2D,
        batchShader = batchShader,
        bindTarget = { events += "bindTarget" },
        targetSize = { 640 to 360 },
        endTarget = { events += "endTarget" },
    )

    @Test
    fun execute_DrawsRecordedUiIntoThePresentedTargetInsideUiState() {
        drawList.drawQuad(0f, 0f, 10f, 10f, 1f, 1f, 1f, 1f)

        pass().execute(Scene())

        assertEquals(listOf("bindTarget", "bindShader", "renderUi 640x360", "endTarget"), events)
        verify { renderer2D.bindShader(batchShader) }
    }

    @Test
    fun execute_WithNothingRecorded_LeavesTheTargetAlone() {
        pass().execute(Scene())

        assertEquals(emptyList<String>(), events)
    }

    @Test
    fun disabledPass_FramesOfRecordedUi_DoNotPileUp() {
        val graph = RenderGraph(device = { null }).apply { addPass(pass().also { it.isEnabled = false }) }
        val scene = Scene()
        val capacity = drawList.vertexData.size

        repeat(100) {
            drawList.pushScissor(0, 0, 100, 100)
            repeat(10) { drawList.drawQuad(0f, 0f, 10f, 10f) }
            graph.execute(scene)
        }

        assertEquals(0, drawList.quadCount)
        assertEquals(0, drawList.scissorDepth)
        assertEquals(capacity, drawList.vertexData.size)
        assertEquals(emptyList<String>(), events)
    }

    @Test
    fun executionOrder_UiIsLastAfterPostProcessAndDebug() {
        val passes = RenderPasses(
            picking = mockk(relaxed = true),
            geometry = mockk(relaxed = true),
            terrain = mockk(relaxed = true),
            vegetation = mockk(relaxed = true),
            cloudMarch = mockk(relaxed = true),
            clouds = mockk(relaxed = true),
            surfaceMarks = mockk(relaxed = true),
            worldText = mockk(relaxed = true),
            water = mockk(relaxed = true),
            transparent = mockk(relaxed = true),
            sceneFrame = mockk(relaxed = true),
            debug = mockk(relaxed = true),
            shadow = mockk(relaxed = true),
            cloudShadow = mockk(relaxed = true),
            postProcess = mockk(relaxed = true),
            ui = mockk(relaxed = true),
            particles = mockk(relaxed = true),
            selectionOutline = mockk(relaxed = true),
        )

        val order = passes.inExecutionOrder()

        assertEquals(
            listOf(
                passes.shadow, passes.cloudShadow, passes.picking, passes.geometry, passes.terrain, passes.vegetation,
                passes.cloudMarch, passes.clouds,
                passes.surfaceMarks, passes.worldText, passes.water, passes.transparent, passes.particles,
                passes.postProcess, passes.selectionOutline, passes.debug, passes.ui,
            ),
            order,
        )
    }
}
