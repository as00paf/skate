package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.ImGuiStyleManager
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.loadFonts
import com.pafoid.skate.editor.imgui.theme.ThemeLibrary
import com.pafoid.skate.editor.settings.AppearanceSettings
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.assets.strings.StringTables
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.StreamingFocus
import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.game.samples.FeatureShowcase
import imgui.ImGui
import imgui.assertion.ImAssertCallback
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * ECS-27: the StreamingFocus the Feature Showcase's terrain ball carries shows Stream Physics (checkbox), Radius Scale
 * (0.1..10) and Priority (-10..10) in the inspector, each labelled and tooltipped in English and French.
 */
class StreamingFocusInspectorTest {
    private val fields = listOf("physics", "radiusScale", "priority")
    private val asserts = mutableListOf<String>()
    private val requested = mutableSetOf<String>()

    private val strings = mockk<StringManager>(relaxed = true) {
        every { getString(any()) } answers { firstArg<String>().also { requested += it } }
        every { getString(any(), *anyVararg()) } answers { firstArg<String>().also { requested += it } }
        every { hasString(any()) } returns true
    }
    private val engine = mockk<Engine>(relaxed = true) {
        every { stringManager } returns strings
        every { eventSystem } returns EventSystem()
        every { logger } returns LoggerService().apply { consoleSink = { _, _ -> } }
    }

    @AfterEach
    fun teardown() {
        ImGuiStyleManager.uiScale = { 1f }
        ImGuiStyleManager.appearance = { AppearanceSettings.THEME_ONLY }
        ImGuiStyleManager.library = ThemeLibrary(emptyList())
        MImGui.strings = null
    }

    /** The focus on the showcase's terrain ball, where the human inspects it. */
    private fun showcaseFocus(): StreamingFocus {
        val assets = mockk<AssetsManager>(relaxed = true).also {
            every { it.loadModel(any()) } returns `3dModel`(mesh = listOf(), skeleton = Skeleton(Bone(0, "root"), 1))
            every { it.loadAnimationSync(any()) } returns Animation("walking", emptyList(), 1f, "walking.fbx")
            every { it.getTexture(any()) } returns Texture()
        }
        val prefabs = PrefabsGenerator(mockk<Engine>(relaxed = true).also { every { it.assetsManager } returns assets })
            .apply { projectAssetsDir = "P\\Assets\\" }
        val scene = FeatureShowcase(prefabs).populate(Scene(FeatureShowcase.SCENE_NAME))
        val ball = scene.getAllChildren().first { it.name == FeatureShowcase.TERRAIN_BALL }
        return checkNotNull(ball.getComponent<StreamingFocus>()) { "the showcase ball has no StreamingFocus" }
    }

    private fun draw(focus: StreamingFocus) {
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
            repeat(2) {
                ImGui.newFrame()
                ImGui.begin("Properties##streaming_focus")
                focus.imgui(engine)
                ImGui.end()
                ImGui.render()
            }
        } finally {
            ImGui.destroyContext()
        }
    }

    @Test
    fun StreamingFocus_ShowcaseBallInspectorDrawsEveryFieldWithItsLabel() {
        ImGuiStyleManager.library = ThemeLibrary.load(File(Assets.Themes.DIR))
        MImGui.strings = strings

        draw(showcaseFocus())

        assertTrue(asserts.isEmpty(), "ImGui asserts: $asserts")
        assertEquals(emptyList<String>(), fields.map { "component.StreamingFocus.$it" }.filter { it !in requested })
    }

    @Test
    fun StreamingFocus_RangesMatchWhatStreamingUses() {
        val radius = FieldRange.of(StreamingFocus::class.java.getDeclaredField("radiusScale"))
        assertEquals(0.1f, radius.clamp(0f))
        assertEquals(10f, radius.clamp(50f))
        val priority = FieldRange.of(StreamingFocus::class.java.getDeclaredField("priority"))
        assertTrue(priority.bounded)
        assertEquals(-10, priority.clamp(-99))
        assertEquals(10, priority.clamp(99))
        assertEquals(FieldKind.BoolField, FieldKind.of(StreamingFocus::class.java.getDeclaredField("physics").type))
    }

    @Test
    fun StreamingFocus_LabelsAndTooltipsAreTranslatedInEnglishAndFrench() {
        val en = StringTables.merged(File(Assets.Strings.EDITOR_STRINGS))
        val fr = StringTables.merged(File(Assets.Strings.EDITOR_STRINGS), "fr")
        for (key in fields.flatMap { listOf("component.StreamingFocus.$it", "component.StreamingFocus.$it.tooltip") }) {
            val english = checkNotNull(en.getProperty(key)) { "EN $key missing" }
            val french = checkNotNull(fr.getProperty(key)) { "FR $key missing" }
            assertNotEquals(english, french, "$key is not translated")
        }
    }
}
