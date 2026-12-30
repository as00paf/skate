package com.pafoid.skate.editor.ui.windows.animation

import com.pafoid.skate.editor.Editor
import com.pafoid.skate.editor.animation.clipeditor.AnimationEditorController
import com.pafoid.skate.editor.automation.UiItem
import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.editor.imgui.keyStrings
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.handlers.projectIn
import com.pafoid.skate.engine.animation.edit.CurveTangent
import com.pafoid.skate.engine.animation.edit.KeyRef
import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.animation.edit.SkClip
import com.pafoid.skate.engine.animation.edit.SkKey
import com.pafoid.skate.engine.animation.edit.SkTrack
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.data.models.animations.AnimationPath
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.testing.orFail
import imgui.ImGui
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension
import org.junit.jupiter.api.io.TempDir
import java.io.File

private const val SHEET_X = 28f
private const val SHEET_ROW = 20f

class AnimationEditorWindowRenderTest {
    @TempDir lateinit var dir: File

    @JvmField
    @RegisterExtension
    val imGuiContext = ImGuiTestHarness.PerTest(theme = "dark")

    private fun frames(window: AnimationEditorWindow, n: Int = 2) = repeat(n) {
        ImGuiTestHarness.frame {
            ImGui.setNextWindowPos(20f, 20f)
            ImGui.setNextWindowSize(1400f, 900f)
            window.imgui()
        }
    }

    @Test
    fun MocapClip_RendersInEveryView() {
        val engine = mockk<Engine>(relaxed = true) {
            every { stringManager } returns keyStrings(mutableSetOf(), known = false)
        }
        val projects = projectIn(dir)
        val skeleton = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true))
            .loadModel("assets/Models/james.glb").skeleton.orFail()
        val walk = SkAnimFormat.fromAnimation(AnimationLoader().loadAnimations("assets/Animations/walking.fbx")[0])
        val file = File(dir, "walking.skanim").apply { writeText(SkAnimFormat.encode(walk)) }
        val undo = UndoRedoManager(mockk(relaxed = true), mockk(relaxed = true))
        val controller = AnimationEditorController(execute = { undo.executeCommand(it) }, rigFor = { skeleton })
        val window = AnimationEditorWindow(engine, mockk<Editor>(relaxed = true), projects, controller).also { it.isOpen.set(true) }

        frames(window) // no clip
        assertTrue(controller.open(file), controller.error)
        frames(window) // dope sheet + cleanup tools
        val hips = walk.tracks.first { it.bone.endsWith("Hips") }.bone
        controller.selectBone(hips)
        window.showCurves()
        frames(window, 3) // curves of the hips' first track
        controller.curveTrack = hips to AnimationPath.ROTATION
        frames(window) // Euler curves
        controller.curveTrack = hips to AnimationPath.TRANSLATION
        val key = controller.shownCurveTrack().orFail().keys[5]
        controller.selectKey(KeyRef(hips, AnimationPath.TRANSLATION, key.time))
        controller.setTangent(CurveTangent.BROKEN)
        controller.setRange(0.2f, 0.6f)
        frames(window) // handles and range drawn
        controller.clearSelection()
        frames(window) // nothing selected: every track offered
        window.showCurves(false)
        frames(window)
        assertEquals(1, undo.getUndoCount(), "drawing alone never edits (only the tangent change)")
    }

    private fun clickAt(window: AnimationEditorWindow, x: Float, y: Float) {
        val io = ImGui.getIO()
        io.addMousePosEvent(x, y)
        frames(window)
        io.addMouseButtonEvent(0, true)
        frames(window)
        io.addMouseButtonEvent(0, false)
        frames(window)
    }

    private fun keyBonesButton(window: AnimationEditorWindow): UiItem {
        UiProbe.active = true
        try {
            frames(window)
            UiProbe.endFrame()
            return UiProbe.lastFrame.last { "btn.animation_editor.key_bones" in it.node.keys }
        } finally {
            UiProbe.active = false
        }
    }

    @Test
    fun KeyBones_AfterAClickInTheSheet_KeysTheSelectedBoneAtThePlayhead() {
        val strings = StringManager(LoggerService().apply { consoleSink = { _, _ -> } }, "en")
        check(strings.loadStrings(Assets.Strings.EDITOR_STRINGS))
        val engine = mockk<Engine>(relaxed = true) { every { stringManager } returns strings }
        val projects = mockk<ProjectManager>(relaxed = true) { every { getProjectDirectory() } returns dir }
        val keys = listOf(SkKey(0f, listOf(0f, 0f, 0f)), SkKey(2f, listOf(2f, 0f, 0f)))
        val head = SkTrack("Head", AnimationPath.TRANSLATION, keys = keys)
        val clip = SkClip(name = "nod", fps = 10f, duration = 2f, tracks = listOf(head))
        val file = File(dir, "nod.skanim").apply { writeText(SkAnimFormat.encode(clip)) }
        val undo = UndoRedoManager(mockk(relaxed = true), mockk(relaxed = true))
        val controller = AnimationEditorController(execute = { undo.executeCommand(it) }, rigFor = { null })
        val window = AnimationEditorWindow(engine, mockk<Editor>(relaxed = true), projects, controller).also { it.isOpen.set(true) }
        assertTrue(controller.open(file), controller.error)

        val button = keyBonesButton(window)
        val headRow = button.maxY + ImGui.getStyle().itemSpacingY + RULER_H + 2.5f * SHEET_ROW
        clickAt(window, SHEET_X + 20f, headRow)
        assertEquals(setOf("Head"), controller.selectedBones)
        clickAt(window, SHEET_X + NAME_W + 300f, headRow)
        assertTrue(controller.time in 0.1f..1.9f, "the click moves the playhead: ${controller.time}")
        assertTrue(controller.selection.isEmpty(), "and deselects the keys")
        clickAt(window, button.centerX, button.centerY)

        val times = controller.clip.orFail().track("Head", AnimationPath.TRANSLATION).orFail().keys.map { it.time }
        assertEquals(listOf(0f, controller.time, 2f), times)
    }

    @Test
    fun IkWeightsTab_RendersEmptyAndWithACurve_WithTranslatedStrings() {
        val asked = HashSet<String>()
        val strings = mockk<StringManager>(relaxed = true)
        every { strings.getString(any()) } answers { firstArg<String>().also { asked += it } }
        every { strings.getString(any(), *anyVararg()) } answers { firstArg<String>().also { asked += it } }
        val engine = mockk<Engine>(relaxed = true) { every { stringManager } returns strings }
        val projects = mockk<ProjectManager>(relaxed = true) { every { getProjectDirectory() } returns dir }
        val file = File(dir, "reach.skanim").apply { writeText(SkAnimFormat.encode(SkClip(name = "reach", duration = 2f))) }
        val undo = UndoRedoManager(mockk(relaxed = true), mockk(relaxed = true))
        val controller = AnimationEditorController(execute = { undo.executeCommand(it) }, rigFor = { null })
        val window = AnimationEditorWindow(engine, mockk<Editor>(relaxed = true), projects, controller).also { it.isOpen.set(true) }
        assertTrue(controller.open(file), controller.error)
        window.showIkWeights()
        frames(window, 3) // no curve yet
        controller.addIkCurve("Left foot")
        controller.setIkCurveSmooth("Left foot", true)
        controller.seek(1.5f)
        controller.keyIkWeight("Left foot", 0f)
        frames(window, 2) // smooth curve, selected key row
        controller.selectIkKey(null)
        frames(window)
        assertNotNull(controller.shownIkCurve())
        assertEquals(3, undo.getUndoCount(), "drawing alone never edits")

        val ikKeys = asked.filter { ".ik." in it || it.endsWith("tab_ik") }
        assertTrue(ikKeys.size >= 10, "IK tab strings asked: $ikKeys")
        for (lang in listOf("animation.properties", "animation_fr.properties")) {
            val table = java.util.Properties().apply { File("src/main/resources/editor/strings/$lang").reader(Charsets.UTF_8).use(::load) }
            ikKeys.forEach { assertTrue(table.containsKey(it), "$it missing in $lang") }
        }
    }

    @Test
    fun WarpRow_RendersWithASelectedWindowAndThePath_WithTranslatedStrings() {
        val asked = HashSet<String>()
        val strings = mockk<StringManager>(relaxed = true)
        every { strings.getString(any()) } answers { firstArg<String>().also { asked += it } }
        every { strings.getString(any(), *anyVararg()) } answers { firstArg<String>().also { asked += it } }
        val engine = mockk<Engine>(relaxed = true) { every { stringManager } returns strings }
        val projects = mockk<ProjectManager>(relaxed = true) { every { getProjectDirectory() } returns dir }
        val skeleton = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true))
            .loadModel("assets/Models/james.glb").skeleton.orFail()
        val walk = AnimationLoader().loadAnimations("assets/Animations/walking.fbx")[0]
        val clip = com.pafoid.skate.templates.showcase.ShowcaseClips.warpClip(walk, skeleton)
        val file = File(dir, "warp.skanim").apply { writeText(SkAnimFormat.encode(clip)) }
        val undo = UndoRedoManager(mockk(relaxed = true), mockk(relaxed = true))
        val controller = AnimationEditorController(execute = { undo.executeCommand(it) }, rigFor = { skeleton })
        val window = AnimationEditorWindow(engine, mockk<Editor>(relaxed = true), projects, controller).also { it.isOpen.set(true) }
        assertTrue(controller.open(file), controller.error)
        frames(window) // the row with an unselected window
        controller.selectWarp(com.pafoid.skate.templates.showcase.FeatureShowcase.WARP_WINDOW)
        controller.warpPreviewTurn = 20f
        frames(window, 3) // inspector and path
        assertTrue(controller.warpPath().orFail().moves, "the baked walk moves its hips")
        assertEquals(0, undo.getUndoCount(), "drawing alone never edits")

        val stillFile = File(dir, "still.skanim").apply { writeText(SkAnimFormat.encode(SkClip(name = "still", duration = 1f,
            warpWindows = listOf(com.pafoid.skate.engine.animation.edit.SkWarpWindow("land", 0.2f, 0.8f))))) }
        assertTrue(controller.open(stillFile), controller.error)
        controller.selectWarp("land")
        frames(window, 2) // no root motion warning

        val warpKeys = asked.filter { "warp" in it }
        assertTrue(warpKeys.size >= 15, "warp strings asked: $warpKeys")
        for (lang in listOf("animation.properties", "animation_fr.properties")) {
            val table = java.util.Properties().apply { File("src/main/resources/editor/strings/$lang").reader(Charsets.UTF_8).use(::load) }
            warpKeys.forEach { assertTrue(table.containsKey(it), "$it missing in $lang") }
        }
    }
}
