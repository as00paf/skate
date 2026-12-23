package com.pafoid.skate.editor.ui.windows.animation

import com.pafoid.skate.editor.Editor
import com.pafoid.skate.editor.animation.controllereditor.AnimatorWindowController
import com.pafoid.skate.editor.animation.controllereditor.AnimatorWindowProject
import com.pafoid.skate.editor.animation.controllereditor.BlendKind
import com.pafoid.skate.editor.animation.controllereditor.ResolvedController
import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.editor.imgui.keyStrings
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.handlers.projectIn
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.graph.ANY_STATE_NODE
import com.pafoid.skate.engine.animation.graph.AnimationControllerAsset
import com.pafoid.skate.engine.animation.graph.ConditionOp
import com.pafoid.skate.engine.animation.graph.ParameterDef
import com.pafoid.skate.engine.animation.graph.ParameterType
import com.pafoid.skate.engine.animation.graph.StateDef
import com.pafoid.skate.engine.animation.graph.TransitionCondition
import com.pafoid.skate.engine.animation.graph.TransitionDef
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.IkChainDef
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.gameplay.CharacterConfigs
import com.pafoid.skate.testing.orFail
import imgui.ImGui
import io.mockk.every
import io.mockk.mockk
import org.joml.Matrix4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension
import org.junit.jupiter.api.io.TempDir
import java.io.File

class AnimatorWindowRenderTest {

    @TempDir
    lateinit var dir: File

    @JvmField
    @RegisterExtension
    val imGuiContext = ImGuiTestHarness.PerTest(theme = "dark")

    private val asset = AnimationControllerAsset(
        "c", "idle", listOf(StateDef("idle", "idle"), StateDef("run", ""), StateDef("jump", "idle")),
        listOf(
            TransitionDef("idle", "run", listOf(TransitionCondition("speed", ConditionOp.GREATER, 1f))),
            TransitionDef("run", "idle", hasExitTime = true),
            TransitionDef("idle", "run", listOf(TransitionCondition("speed", ConditionOp.TRUE))),
            TransitionDef(null, "jump", listOf(TransitionCondition("kick", ConditionOp.TRIGGER)), exceptFrom = listOf("run")),
        ),
        parameters = listOf(ParameterDef("speed", ParameterType.FLOAT, 1f), ParameterDef("on", ParameterType.BOOL)),
    )

    private fun frames(window: AnimatorWindow, n: Int = 2) = repeat(n) {
        ImGuiTestHarness.frame {
            ImGui.setNextWindowPos(20f, 20f)
            ImGui.setNextWindowSize(1400f, 700f)
            window.imgui()
        }
    }

    @Test
    fun EveryPanel_Renders() {
        val engine = mockk<Engine>(relaxed = true) {
            every { stringManager } returns keyStrings(mutableSetOf(), known = false)
        }
        val projects = projectIn(dir)
        val file = File(dir, "c.controller.json").apply { writeText(asset.toJson()) }
        val undo = UndoRedoManager(mockk(relaxed = true), mockk(relaxed = true))
        val controller = AnimatorWindowController(
            execute = { undo.executeCommand(it) },
            resolve = { p ->
                when {
                    File(p).isFile -> ResolvedController(p, File(p), File(p).readText())
                    p == Assets.Configs.SKATER_CONTROLLER ->
                        ResolvedController(p, null, CharacterConfigs.readText(p).orFail())
                    else -> null
                }
            },
            project = AnimatorWindowProject { dir },
        )
        val window = AnimatorWindow(engine, mockk<Editor>(relaxed = true), projects, controller).also { it.isOpen.set(true) }

        frames(window) // no controller: the empty page
        assertTrue(controller.open(file.absolutePath))
        frames(window) // nothing selected: controller settings
        controller.select("idle"); frames(window)
        controller.select("run"); frames(window)
        controller.select(ANY_STATE_NODE); frames(window)
        controller.selectNodes(setOf("idle", "run")); frames(window)
        controller.selectTransition(0); frames(window) // shares its arrow with transition 2
        controller.selectTransition(3); frames(window) // Any State, except-from list
        controller.transitions.startConnect("idle"); frames(window); controller.transitions.cancelConnect()

        val character = Animator(animations = mutableListOf(Animation("idle", emptyList(), 1f, "idle.glb")))
        character.controllerPath = file.absolutePath
        assertTrue(character.resolveController(LoggerService(), Skeleton(Bone(0, "root", Matrix4f()), 1)))
        controller.preview = character
        controller.clearSelection()
        character.stateMachine.orFail().parameters.setFloat("speed", 2f)
        character.stateMachine.orFail().update(0.1f)
        frames(window, 3)
        assertEquals("run", controller.liveMachine.orFail().nextState ?: controller.liveMachine.orFail().currentState)

        assertTrue(controller.open(Assets.Configs.SKATER_CONTROLLER))
        controller.select("idle")
        frames(window)
        assertEquals(0, undo.getUndoCount(), "drawing alone never edits")
    }
}

class AnimatorWindowBlendTreeRenderTest {
    @TempDir
    lateinit var dir: File

    @JvmField
    @RegisterExtension
    val imGuiContext = ImGuiTestHarness.PerTest(theme = "dark")

    private fun frames(window: AnimatorWindow, n: Int = 2) = repeat(n) {
        ImGuiTestHarness.frame {
            ImGui.setNextWindowPos(20f, 20f)
            ImGui.setNextWindowSize(1400f, 700f)
            window.imgui()
        }
    }

    @Test
    fun BlendTrees_Render() {
        val engine = mockk<Engine>(relaxed = true) {
            every { stringManager } returns keyStrings(mutableSetOf(), known = false)
        }
        val projects = projectIn(dir)
        val asset = AnimationControllerAsset("c", "walk", listOf(StateDef("walk", "walk"), StateDef("strafe", "walk")))
        val file = File(dir, "c.controller.json").apply { writeText(asset.toJson()) }
        val undo = UndoRedoManager(mockk(relaxed = true), mockk(relaxed = true))
        val controller = AnimatorWindowController(
            execute = { undo.executeCommand(it) },
            resolve = { p -> File(p).takeIf { it.isFile }?.let { ResolvedController(p, it, it.readText()) } },
        )
        controller.preview = Animator(animations = mutableListOf(Animation("walk", emptyList(), 1f, "walk.glb"), Animation("run", emptyList(), 1f, "run.glb")))
        val window = AnimatorWindow(engine, mockk<Editor>(relaxed = true), projects, controller).also { it.isOpen.set(true) }
        assertTrue(controller.open(file.absolutePath))

        controller.select("walk"); frames(window) // a clip: the Make blend tree buttons
        val oneD = controller.blendTrees.create("walk", BlendKind.ONE_D).orFail()
        controller.blendTrees.addMotion(oneD, controller.clipOptions().first { it.name == "run" })
        frames(window)
        val twoD = controller.blendTrees.create("strafe", BlendKind.TWO_D).orFail()
        controller.blendTrees.addMotion(twoD, controller.clipOptions().first { it.name == "run" })
        controller.select("strafe"); frames(window)
        val before = undo.getUndoCount()

        assertTrue(controller.save())
        val character = controller.preview.orFail()
        character.controllerPath = file.absolutePath
        assertTrue(character.resolveController(LoggerService(), Skeleton(Bone(0, "root", Matrix4f()), 1)))
        character.stateMachine.orFail().parameters.setFloat("moveX", 0.5f)
        frames(window)
        controller.select("walk"); frames(window)
        assertEquals(before, undo.getUndoCount(), "drawing alone never edits")
    }

    @Test
    fun IkWeights_Render() {
        val engine = mockk<Engine>(relaxed = true) {
            every { stringManager } returns keyStrings(mutableSetOf(), known = false)
        }
        val projects = projectIn(dir)
        val asset = AnimationControllerAsset(
            "c", "walk",
            listOf(StateDef("walk", "walk"), StateDef("ride", "walk", ik = mapOf("Left foot" to 0f, "Gone" to 0.5f))),
        )
        val file = File(dir, "c.controller.json").apply { writeText(asset.toJson()) }
        val undo = UndoRedoManager(mockk(relaxed = true), mockk(relaxed = true))
        val controller = AnimatorWindowController(
            execute = { undo.executeCommand(it) },
            resolve = { p -> File(p).takeIf { it.isFile }?.let { ResolvedController(p, it, it.readText()) } },
        )
        val animator = Animator(animations = mutableListOf(Animation("walk", emptyList(), 1f, "walk.glb")))
        val character = GameObject("Skater")
        character.addComponent(animator)
        character.addComponent(IkSetup(mutableListOf(IkChainDef("Left foot"), IkChainDef("Right foot"), IkChainDef("Look"))))
        controller.preview = animator
        val window = AnimatorWindow(engine, mockk<Editor>(relaxed = true), projects, controller).also { it.isOpen.set(true) }
        assertTrue(controller.open(file.absolutePath))

        controller.select("walk"); frames(window) // empty: hint and chain picker
        controller.select("ride"); frames(window) // rows, one unknown chain
        val before = undo.getUndoCount()
        animator.controllerPath = file.absolutePath
        assertTrue(animator.resolveController(LoggerService(), Skeleton(Bone(0, "root", Matrix4f()), 1)))
        frames(window) // play mode: live weights
        assertEquals(1f, controller.ikWeights.live("Left foot"))
        assertEquals(before, undo.getUndoCount(), "drawing alone never edits")
    }
}

class AnimatorWindowWrittenParametersRenderTest {
    @TempDir
    lateinit var dir: File

    @JvmField
    @RegisterExtension
    val imGuiContext = ImGuiTestHarness.PerTest(theme = "dark")

    @Test
    fun WrittenParameters_Render() {
        val engine = mockk<Engine>(relaxed = true) {
            every { stringManager } returns keyStrings(mutableSetOf(), known = false)
        }
        val projects = projectIn(dir)
        val file = File(dir, "c.controller.json").apply { writeText(AnimationControllerAsset("c", "idle", listOf(StateDef("idle", ""))).toJson()) }
        val undo = UndoRedoManager(mockk(relaxed = true), mockk(relaxed = true))
        val controller = AnimatorWindowController(
            execute = { undo.executeCommand(it) },
            resolve = { p -> File(p).takeIf { it.isFile }?.let { ResolvedController(p, it, it.readText()) } },
        )
        val skater = Animator()
        GameObject("Skater").also {
            it.addComponent(skater)
            it.addComponent(PlayerController())
            it.addComponent(SkateStateComponent())
        }
        controller.preview = skater
        val window = AnimatorWindow(engine, mockk<Editor>(relaxed = true), projects, controller).also { it.isOpen.set(true) }
        assertTrue(controller.open(file.absolutePath))
        repeat(2) { frame(window) }
        assertTrue(controller.parameterEdits.characterParameters().isNotEmpty())
        assertTrue(controller.parameterEdits.declareAllCharacterParameters())
        repeat(2) { frame(window) }
        assertTrue(controller.parameterEdits.characterParameters().isEmpty())
        assertEquals(1, undo.getUndoCount(), "drawing alone never edits")
    }

    private fun frame(window: AnimatorWindow) {
        ImGuiTestHarness.frame {
            ImGui.setNextWindowPos(20f, 20f)
            ImGui.setNextWindowSize(1400f, 700f)
            window.imgui()
        }
    }
}

class AnimatorWindowIconButtonsTest {
    @Test
    fun NoIconInASmallButton() {
        val sources = File("src/main/kotlin/com/pafoid/skate/editor/ui/windows/animation")
            .listFiles { f -> f.name.startsWith("Animator") && f.extension == "kt" }.orFail()
            .associate { it.name to it.readText() }
        assertTrue(sources.size > 1)
        sources.forEach { (name, src) ->
            assertTrue(!Regex("""smallButton\(\s*"?\$?\{?Icons\.""").containsMatchIn(src), "$name: use iconButton/iconLabelButton for icons")
        }
        assertTrue(sources.getValue("AnimatorUi.kt").contains("WindowHeader.buttonSize()"))
    }
}
