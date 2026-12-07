package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.ImGuiStyleManager
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.loadFonts
import com.pafoid.skate.editor.imgui.theme.ThemeLibrary
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.ik.IkPreset
import com.pafoid.skate.engine.animation.procedural.TestHumanoid
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.IkChainDef
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import imgui.ImGui
import imgui.assertion.ImAssertCallback
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * ANI-31: the IkSetup inspector draws headless (real ImGui frames, no GPU) with its preset picker, IK preview toggle and
 * a "Create target here" button per chain, with balanced ImGui stacks and only string keys, at a wide and a narrow width.
 */
class IkSetupInspectorRenderTest {
    private val asserts = mutableListOf<String>()
    private val requested = mutableSetOf<String>()

    private val strings = mockk<StringManager>(relaxed = true) {
        every { getString(any()) } answers { firstArg<String>().also { requested += it }.let { "!!$it!!" } }
        every { getString(any(), *anyVararg()) } answers { firstArg<String>().also { requested += it }.let { "!!$it!!" } }
        every { hasString(any()) } returns false
    }
    private val engine = mockk<Engine>(relaxed = true) {
        every { stringManager } returns strings
        every { eventSystem } returns EventSystem()
        every { logger } returns LoggerService().apply { consoleSink = { _, _ -> } }
    }

    @AfterEach
    fun teardown() {
        ImGuiStyleManager.library = ThemeLibrary(emptyList())
        MImGui.strings = null
        ikSetupInspectorExpandAll = false
    }

    private fun setup(chains: List<IkChainDef>) = IkSetup(chains.toMutableList()).also {
        GameObject("Hero").addComponent(Transform()).addComponent(SkeletonComponent(SkeletonPose(TestHumanoid.skeleton())))
            .addComponent(Animator()).addComponent(it)
    }

    private fun draw(setup: IkSetup, width: Float) {
        ImGui.createContext()
        ImGui.setAssertCallback(object : ImAssertCallback() {
            override fun imAssertCallback(assertion: String, line: Int, file: String) { asserts += "$assertion ($file:$line)" }
        })
        val io = ImGui.getIO()
        io.iniFilename = null
        io.loadFonts(javaClass.getResourceAsStream(Assets.Fonts.FONTS_FILE)!!.readAllBytes())
        io.setDisplaySize(1600f, 1000f)
        io.deltaTime = 1f / 60f
        ImGuiStyleManager.invalidate()
        ImGuiStyleManager.sync("dark")
        try {
            repeat(3) {
                ImGui.newFrame()
                ImGui.setNextWindowPos(20f, 20f)
                ImGui.setNextWindowSize(width, 960f)
                ImGui.begin("Properties##ik_probe")
                ikSetupInspectorExpandAll = true
                setup.imgui(engine)
                ImGui.end()
                ImGui.render()
            }
        } finally {
            ImGui.destroyContext()
        }
    }

    @Test
    fun IkSetupInspector_DrawsPresetPreviewAndCreateTarget_WithBalancedStacks() {
        ImGuiStyleManager.library = ThemeLibrary.load(File(Assets.Themes.DIR))
        MImGui.strings = strings
        for (preset in IkPreset.entries) {
            for (width in listOf(460f, 240f)) {
                draw(setup(preset.chains), width)
                assertTrue(asserts.isEmpty(), "ImGui asserts with $preset at $width: $asserts")
            }
        }
        val expected = listOf(
            "component.IkSetup.preset", "component.IkSetup.preset.custom",
            "component.IkSetup.preview", "component.IkSetup.createTarget", "component.IkChainDef.target",
        )
        assertEquals(emptyList<String>(), expected.filter { it !in requested }, "keys the inspector should have drawn")
    }

    /** ANI-46: the Parkour preset's HIPS and CHAIN rows draw, and every key they ask for is in EN and FR. */
    @Test
    fun IkSetupInspector_HipsAndChainKinds_DrawWithTranslatedStrings() {
        ImGuiStyleManager.library = ThemeLibrary.load(File(Assets.Themes.DIR))
        MImGui.strings = strings
        draw(setup(IkPreset.PARKOUR.chains), 460f)
        assertTrue(asserts.isEmpty(), "$asserts")
        val wanted = listOf(
            "component.IkChainDef.bone.hips", "component.IkChainDef.bone.chain.0", "component.IkChainDef.bone.chain.1",
            "component.IkChainDef.maxReach", "component.IkChainDef.maxBendDegrees",
        )
        assertEquals(emptyList<String>(), wanted.filter { it !in requested }, "drawn keys")
        // Enum labels (kinds, presets) are checked in EN and FR by IkSetupInspectorTest.
        val asked = requested.filter { it.startsWith("component.IkChainDef") }
        for (lang in listOf("", "_fr")) {
            val table = java.util.Properties()
            for (file in listOf("animation", "components")) {
                File("src/main/resources/editor/strings/$file$lang.properties").reader(Charsets.UTF_8).use(table::load)
            }
            asked.forEach { assertTrue(table.containsKey(it), "$it missing in$lang") }
        }
    }

    @Test
    fun IkSetupInspector_CustomChainsAndAnEmptySetupDraw() {
        ImGuiStyleManager.library = ThemeLibrary.load(File(Assets.Themes.DIR))
        MImGui.strings = strings
        draw(setup(IkPreset.SKATER.chains.drop(1)), 460f)
        draw(setup(emptyList()), 460f)
        assertTrue(asserts.isEmpty(), "$asserts")
        assertTrue("inspector.list.empty" in requested)
    }
}
