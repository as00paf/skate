package com.pafoid.skate.editor.ui.windows.animation

import com.pafoid.skate.editor.Editor
import com.pafoid.skate.editor.animation.clipeditor.AnimationEditorController
import com.pafoid.skate.editor.imgui.ImGuiStyleManager
import com.pafoid.skate.editor.imgui.loadFonts
import com.pafoid.skate.editor.imgui.theme.ThemeLibrary
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.animation.edit.CurveTangent
import com.pafoid.skate.engine.animation.edit.KeyRef
import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.animation.edit.SkClip
import com.pafoid.skate.engine.animation.edit.SkIkCurve
import com.pafoid.skate.engine.animation.edit.SkWeightKey
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.data.models.animations.AnimationPath
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * Renders the real Animation editor (real ImGui frames, no GPU) on a mocap clip (walking.fbx on the skater rig) through
 * the dope sheet, the curve editor (rotation and translation curves, handles, a range) and the cleanup tools. ImGui
 * aborts on unbalanced scopes, so finished frames mean the layout code is sound.
 */
class AnimationEditorWindowRenderTest {
    @TempDir lateinit var dir: File

    @BeforeEach
    fun setup() {
        ImGui.createContext()
        val io = ImGui.getIO()
        io.iniFilename = null
        io.loadFonts(javaClass.getResourceAsStream(Assets.Fonts.FONTS_FILE)!!.readAllBytes())
        io.setDisplaySize(1600f, 1000f)
        io.deltaTime = 1f / 60f
        ImGuiStyleManager.invalidate()
        ImGuiStyleManager.library = ThemeLibrary.load(File(Assets.Themes.DIR))
        ImGuiStyleManager.sync("dark")
    }

    @AfterEach
    fun teardown() {
        ImGuiStyleManager.library = ThemeLibrary(emptyList())
        ImGui.destroyContext()
    }

    private fun frames(window: AnimationEditorWindow, n: Int = 2) = repeat(n) {
        ImGui.newFrame()
        ImGui.setNextWindowPos(20f, 20f)
        ImGui.setNextWindowSize(1400f, 900f)
        window.imgui()
        ImGui.render()
    }

    @Test
    fun MocapClip_RendersInEveryView() {
        val strings = mockk<StringManager>(relaxed = true)
        every { strings.getString(any()) } answers { firstArg() }
        every { strings.getString(any(), *anyVararg()) } answers { firstArg() }
        val engine = mockk<Engine>(relaxed = true) { every { stringManager } returns strings }
        val projects = mockk<ProjectManager>(relaxed = true) { every { getProjectDirectory() } returns dir }
        val skeleton = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true)).loadModel("assets/Models/james.glb").skeleton!!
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
        val key = controller.shownCurveTrack()!!.keys[5]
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

    /**
     * The IK weights tab, empty and with a smooth curve and a selected key; every string it asks for exists in EN and
     * FR.
     */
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

    /**
     * The Warp row with a selected window, its inspector and the root path preview on the real walk; every warp string
     * exists in EN and FR.
     */
    @Test
    fun WarpRow_RendersWithASelectedWindowAndThePath_WithTranslatedStrings() {
        val asked = HashSet<String>()
        val strings = mockk<StringManager>(relaxed = true)
        every { strings.getString(any()) } answers { firstArg<String>().also { asked += it } }
        every { strings.getString(any(), *anyVararg()) } answers { firstArg<String>().also { asked += it } }
        val engine = mockk<Engine>(relaxed = true) { every { stringManager } returns strings }
        val projects = mockk<ProjectManager>(relaxed = true) { every { getProjectDirectory() } returns dir }
        val skeleton = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true)).loadModel("assets/Models/james.glb").skeleton!!
        val walk = AnimationLoader().loadAnimations("assets/Animations/walking.fbx")[0]
        val clip = com.pafoid.skate.game.samples.FeatureShowcase.warpClip(walk, skeleton)
        val file = File(dir, "warp.skanim").apply { writeText(SkAnimFormat.encode(clip)) }
        val undo = UndoRedoManager(mockk(relaxed = true), mockk(relaxed = true))
        val controller = AnimationEditorController(execute = { undo.executeCommand(it) }, rigFor = { skeleton })
        val window = AnimationEditorWindow(engine, mockk<Editor>(relaxed = true), projects, controller).also { it.isOpen.set(true) }
        assertTrue(controller.open(file), controller.error)
        frames(window) // the row with an unselected window
        controller.selectWarp(com.pafoid.skate.game.samples.FeatureShowcase.WARP_WINDOW)
        controller.warpPreviewTurn = 20f
        frames(window, 3) // inspector and path
        assertTrue(controller.warpPath()!!.moves, "the baked walk moves its hips")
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
