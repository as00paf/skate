package com.pafoid.skate.editor.commands.editor

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.CommandCategory
import com.pafoid.skate.editor.commands.CompositeCommand
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.events.RenderGraphAction
import com.pafoid.skate.editor.project.Project
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.handlers.RenderGraphActionHandler
import com.pafoid.skate.engine.attachComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.render.post.PostProcessComponent
import com.pafoid.skate.engine.render.post.PostProcessParam
import com.pafoid.skate.engine.render.graph.RenderGraph
import com.pafoid.skate.engine.render.renderer.passes.BaseRenderPass
import com.pafoid.skate.engine.render.renderer.passes.StagedRenderPass
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** EDT-54 §6, EDT-120: render graph toggles as undoable commands run by the handler. */
class SetRenderPassEnabledCommandTest {
    private class Pass(override val name: String, override val canDisable: Boolean = true) : BaseRenderPass()

    /** Stands for the post-processing pass: two stages whose flags are saved data (REN-45 §4.1). */
    private class Staged(override val name: String) : BaseRenderPass(), StagedRenderPass {
        val flags = booleanArrayOf(true, false)
        override val stageCount: Int get() = 2
        override fun stageId(index: Int): String = listOf("BLOOM", "SSAO")[index]
        override fun stageLabelKey(index: Int): String = "lbl.$index"
        override fun isStageEnabled(index: Int): Boolean = flags[index]
        override fun setStageEnabled(index: Int, enabled: Boolean): Boolean { flags[index] = enabled; return true }
    }

    private val debug = Pass("DebugPass")
    private val shadow = Pass("ShadowPass")
    private val geometry = Pass("GeometryPass", canDisable = false)
    private val post = Staged("PostProcessPass")
    private val graph = RenderGraph { null }.apply { addPass(shadow); addPass(geometry); addPass(debug); addPass(post) }

    /** Runs commands right away and keeps the ones that would go into the history. */
    private val history = mutableListOf<Command>()
    private val undo = mockk<UndoRedoManager>().also { u ->
        every { u.executeCommand(any()) } answers { firstArg<Command>().also { it.execute(); history += it } }
    }

    @Test
    fun SwitchesAPassOffAndBack_AndIsUndoable() {
        val command = SetRenderPassEnabledCommand(graph, "DebugPass", false)
        assertEquals(CommandCategory.UNDOABLE, command.getCategory())
        command.execute()
        assertTrue(command.applied && command.wasSuccessful())
        assertFalse(debug.isEnabled)
        command.undo()
        assertTrue(debug.isEnabled)
        command.execute()
        assertFalse(debug.isEnabled, "redo")
        assertEquals("window.render_graph", command.getTargetName())
    }

    @Test
    fun StageToggle_UndoRedo() {
        val command = SetRenderPassEnabledCommand(graph, "PostProcessPass", true, stageId = "SSAO")
        command.execute()
        assertTrue(post.flags[1])
        command.undo()
        assertFalse(post.flags[1])
        command.execute()
        assertTrue(post.flags[1])
    }

    @Test
    fun Undo_RestoresTheStateBefore_NotTheOpposite() {
        // Bloom is already on: switching it on changes nothing, so its undo must not switch it off.
        val command = SetRenderPassEnabledCommand(graph, "PostProcessPass", true, stageId = "BLOOM")
        command.execute()
        command.undo()
        assertTrue(post.flags[0])
    }

    @Test
    fun RequiredPass_IsNotChanged_AndNotRecorded() {
        val command = SetRenderPassEnabledCommand(graph, "GeometryPass", false)
        command.execute()
        assertFalse(command.applied || command.wasSuccessful())
        command.undo()
        assertTrue(geometry.isEnabled)
    }

    @Test
    fun UnknownStage_IsNotApplied() {
        val command = SetRenderPassEnabledCommand(graph, "DebugPass", false, stageId = "FXAA")
        command.execute()
        assertFalse(command.applied)
        assertTrue(debug.isEnabled)
    }

    @Test
    fun Handler_RunsWindowRequests_EnableAllIsOneStep_AndAProjectOpensWithEveryPassOn() {
        val events = EventSystem()
        RenderGraphActionHandler(events, undo, { graph })

        events.publish(RenderGraphAction.SetPassEnabled("DebugPass", false))
        events.publish(RenderGraphAction.SetPassEnabled("ShadowPass", false))
        assertFalse(debug.isEnabled || shadow.isEnabled)

        history.clear()
        events.publish(RenderGraphAction.EnableAll)
        assertTrue(debug.isEnabled && shadow.isEnabled)
        val step = history.single() as CompositeCommand
        assertEquals(RenderGraphActionHandler.ENABLE_ALL_KEY, step.displayNameKey)
        step.undo()
        assertFalse(debug.isEnabled || shadow.isEnabled, "one undo switches both back off")
        step.execute()

        history.clear()
        events.publish(RenderGraphAction.EnableAll)
        assertTrue(history.isEmpty(), "nothing to enable: nothing recorded")

        events.publish(RenderGraphAction.SetPassEnabled("DebugPass", false))
        events.publish(RenderGraphAction.SetPassEnabled("PostProcessPass", true, "SSAO"))
        history.clear()
        events.publish(ProjectEvent.Opened(mockk<Project>(relaxed = true)))
        assertTrue(debug.isEnabled, "whole-pass toggles are session-only: a project opens with every pass on")
        assertTrue(post.flags[1], "stage flags are saved data: opening a project does not touch them")
        assertTrue(history.isEmpty(), "opening a project records no undo step")
    }

    @Test
    fun StageToggle_MarksTheSceneUnsaved_OnlyWhenTheSceneOverridesTheEffect() {
        // REN-45 §4.1: a stage toggle writes the scene when it overrides that flag, else the project defaults.
        val scene = Scene("s")
        val overrides = PostProcessComponent(overrides = setOf(PostProcessParam.SSAO_ENABLED))
        scene.attachComponent(overrides)
        val events = EventSystem()
        RenderGraphActionHandler(events, undo, { graph }) { scene }

        events.publish(RenderGraphAction.SetPassEnabled("PostProcessPass", false, "BLOOM"))
        assertFalse(scene.isDirty, "bloom comes from the project: the scene file is unchanged")

        events.publish(RenderGraphAction.SetPassEnabled("PostProcessPass", true, "SSAO"))
        assertTrue(scene.isDirty, "SSAO is overridden by the scene")
        scene.isDirty = false
        history.last().undo()
        assertTrue(scene.isDirty, "undo changes the scene again")
    }
}
