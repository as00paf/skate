package com.pafoid.skate.editor.ui.actions

import com.pafoid.skate.engine.attachComponent
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.render.graph.RenderGraph
import com.pafoid.skate.engine.render.post.PostProcessComponent
import com.pafoid.skate.engine.render.post.PostProcessParam
import com.pafoid.skate.engine.render.renderer.passes.BaseRenderPass
import com.pafoid.skate.engine.render.renderer.passes.StagedRenderPass
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RenderPassTogglesTest {
    private class Pass(override val name: String, override val canDisable: Boolean = true) : BaseRenderPass()

    private class Staged(override val name: String) : BaseRenderPass(), StagedRenderPass {
        val flags = booleanArrayOf(true, false)
        override val stageCount: Int get() = 2
        override fun stageId(index: Int): String = listOf("BLOOM", "SSAO")[index]
        override fun stageLabelKey(index: Int): String = "lbl.$index"
        override fun isStageEnabled(index: Int): Boolean = flags[index]
        override fun setStageEnabled(index: Int, enabled: Boolean): Boolean {
            flags[index] = enabled
            return true
        }
    }

    private val debug = Pass("DebugPass")
    private val shadow = Pass("ShadowPass")
    private val geometry = Pass("GeometryPass", canDisable = false)
    private val post = Staged("PostProcessPass")
    private val graph = RenderGraph { null }.apply { addPass(shadow); addPass(geometry); addPass(debug); addPass(post) }

    @Test
    fun SwitchesAPassOffAndBack() {
        assertTrue(RenderPassToggles.setEnabled(graph, "DebugPass", false))
        assertFalse(debug.isEnabled)
        assertTrue(RenderPassToggles.setEnabled(graph, "DebugPass", true))
        assertTrue(debug.isEnabled)
    }

    @Test
    fun SwitchesAStage() {
        assertTrue(RenderPassToggles.setEnabled(graph, "PostProcessPass", true, stageId = "SSAO"))
        assertTrue(post.flags[1])
    }

    @Test
    fun RequiredPassUnknownPassAndUnknownStage_AreNotChanged() {
        assertFalse(RenderPassToggles.setEnabled(graph, "GeometryPass", false))
        assertTrue(geometry.isEnabled)
        assertFalse(RenderPassToggles.setEnabled(graph, "NoSuchPass", false))
        assertFalse(RenderPassToggles.setEnabled(graph, "DebugPass", false, stageId = "FXAA"))
        assertTrue(debug.isEnabled)
    }

    @Test
    fun EnableAll_SwitchesEveryPassBackOn_ButLeavesStageFlags() {
        RenderPassToggles.setEnabled(graph, "DebugPass", false)
        RenderPassToggles.setEnabled(graph, "ShadowPass", false)
        RenderPassToggles.setEnabled(graph, "PostProcessPass", false, stageId = "BLOOM")
        assertEquals(listOf("ShadowPass", "DebugPass"), RenderPassToggles.disabledPasses(graph))
        RenderPassToggles.enableAll(graph)
        assertTrue(debug.isEnabled && shadow.isEnabled)
        assertTrue(RenderPassToggles.disabledPasses(graph).isEmpty())
        assertFalse(post.flags[0], "stage flags are saved data: Enable all does not touch them")
    }

    @Test
    fun StageToggle_MarksTheSceneUnsaved_OnlyWhenTheSceneOverridesTheEffect() {
        val scene = Scene("s")
        scene.attachComponent(PostProcessComponent(overrides = setOf(PostProcessParam.SSAO_ENABLED)))

        RenderPassToggles.setEnabled(graph, "PostProcessPass", false, "BLOOM", scene)
        assertFalse(scene.isDirty, "bloom comes from the project: the scene file is unchanged")

        RenderPassToggles.setEnabled(graph, "PostProcessPass", true, "SSAO", scene)
        assertTrue(scene.isDirty, "SSAO is overridden by the scene")
    }
}
