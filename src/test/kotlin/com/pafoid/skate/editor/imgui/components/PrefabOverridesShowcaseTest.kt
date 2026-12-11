package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.events.PrefabAction
import com.pafoid.skate.editor.imgui.ImGuiStyleManager
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.loadFonts
import com.pafoid.skate.editor.imgui.theme.ThemeLibrary
import com.pafoid.skate.editor.settings.AppearanceSettings
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.handlers.PrefabActionHandler
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.assets.strings.StringTables
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.prefab.PrefabInstance
import com.pafoid.skate.engine.ecs.prefab.PrefabOverrideKey
import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.game.samples.FeatureShowcase
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import imgui.ImGui
import imgui.assertion.ImAssertCallback
import io.mockk.every
import io.mockk.mockk
import com.pafoid.skate.editor.events.PlayModeAction
import com.pafoid.skate.editor.ui.handlers.PlayModeHandler
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.ecs.prefab.PrefabStage
import com.pafoid.skate.engine.events.EngineAction
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Prefab overrides, through the human's path: create a Feature Showcase project in the editor, select `[Prefabs] Instance`, see
 * its overrides listed in the inspector, Revert the material (the crate turns grey again), then Undo (orange again).
 */
class PrefabOverridesShowcaseTest {
    // Not @TempDir: copied bundled assets can stay locked on Windows and fail JUnit's cleanup.
    private val dir: File = kotlin.io.path.createTempDirectory("prefab-overrides").toFile()
    private val serializer = Serializer()
    private val logger = LoggerService().apply { consoleSink = { _, _ -> } }
    private val events = EventSystem(logger)
    private val asserts = mutableListOf<String>()
    private val requested = mutableSetOf<String>()
    private var modelLoads = 0
    private val materialKey = PrefabOverrideKey.of("", "RenderComponent#0", "material")
    private val translationKey = PrefabOverrideKey.of("", "Transform#0", "translation")
    private val nameKey = PrefabOverrideKey.of("", PrefabOverrideKey.OBJECT, "name")

    private val strings = mockk<StringManager>(relaxed = true) {
        every { getString(any()) } answers { firstArg<String>().also { requested += it } }
        every { getString(any(), *anyVararg()) } answers { firstArg<String>().also { requested += it } }
        every { hasString(any()) } returns true
    }
    private val assets = mockk<AssetsManager>(relaxed = true).also {
        val skeleton = Skeleton(Bone(0, "root"), 1)
        // As the real loader: the bone-less cube has no skeleton (a skeleton is saved with the model).
        every { it.loadModel(any()) } answers {
            modelLoads++
            `3dModel`(firstArg(), skeleton = skeleton.takeUnless { firstArg<String>().endsWith("cube.obj") })
        }
        every { it.loadAnimationSync(any()) } answers { Animation("clip", emptyList(), 1f, firstArg()) }
        every { it.getTexture(any()) } answers { Texture(filePath = firstArg()) }
    }
    private val sceneManager = SceneManager(assets, events, serializer, mockk(relaxed = true), logger)
    private val engine = mockk<Engine>(relaxed = true).also {
        every { it.eventSystem } returns events
        every { it.sceneManager } returns sceneManager
        every { it.serializer } returns serializer
        every { it.assetsManager } returns assets
        every { it.stringManager } returns strings
        every { it.logger } returns logger
    }

    @AfterEach
    fun teardown() {
        ImGuiStyleManager.uiScale = { 1f }
        ImGuiStyleManager.appearance = { AppearanceSettings.THEME_ONLY }
        ImGuiStyleManager.library = ThemeLibrary(emptyList())
        MImGui.strings = null
        runCatching { dir.deleteRecursively() }
    }

    private fun createShowcase(name: String = "P"): GameObject {
        every { engine.prefabsGenerator } returns PrefabsGenerator(engine)
        val created = ProjectManager(engine).createProject(name, dir, NewProjectSettings(template = FeatureShowcaseTemplate.ID))
        assertTrue(created.isSuccess, created.exceptionOrNull()?.stackTraceToString())
        return sceneManager.currentScene!!.getAllChildren().single { it.name == FeatureShowcase.PREFAB_INSTANCE }
    }

    private fun GameObject.color(): Vector4f = getComponent<RenderComponent>()!!.material!!.baseColor

    private fun drawInspector(marker: PrefabInstance) {
        ImGuiStyleManager.library = ThemeLibrary.load(File(Assets.Themes.DIR))
        MImGui.strings = strings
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
                ImGui.begin("Properties##prefab_instance")
                marker.imgui(engine)
                ImGui.end()
                ImGui.render()
            }
        } finally {
            ImGui.destroyContext()
        }
    }

    @Test
    fun ShowcaseInstance_InspectorListsItsOverridesAndRevertIsUndoable() {
        val instance = createShowcase()
        val marker = instance.getComponent<PrefabInstance>()!!
        assertTrue(File(dir, "P/Assets/${FeatureShowcase.PREFAB_FILE}").isFile, "the showcase prefab file was not written")

        // The inspector finds the project's prefab and lists the crate's name, colour and place.
        val view = PrefabOverridesView()
        val state = view.state(serializer, instance, marker)
        assertNotNull(state.asset, "prefab '${marker.prefabId}' not found in the created project")
        assertEquals(setOf(nameKey, materialKey, translationKey), state.rows.map { it.key }.toSet(), state.rows.joinToString { "${it.key}=${it.value}" })
        assertTrue(state.rows.any { it.label == "RenderComponent › material" })

        drawInspector(marker)
        assertTrue(asserts.isEmpty(), "ImGui asserts: $asserts")
        assertTrue(listOf("component.PrefabInstance.overrides", "inspector.prefab.revert", "inspector.prefab.apply",
            "inspector.prefab.apply_all", "inspector.prefab.revert_all").all { it in requested }, "$requested")

        // Revert, as the row's button does: the crate goes back to the prefab's grey, keeping its name and place.
        val history = UndoRedoManager(events, logger)
        PrefabActionHandler(events, history, serializer, sceneManager)
        val placed = Vector4f(instance.color())
        val loadsBefore = modelLoads
        events.publish(PrefabAction.RevertOverride(instance, materialKey, state.asset!!))
        assertNotEquals(FeatureShowcase.PREFAB_OVERRIDE_COLOR, instance.color())
        assertEquals(Vector4f(0.55f, 0.55f, 0.55f, 1f), instance.color())
        assertEquals(FeatureShowcase.PREFAB_INSTANCE, instance.name)
        assertTrue(modelLoads > loadsBefore, "the rebuilt crate's model was not loaded")
        assertEquals(setOf(nameKey, translationKey), view.state(serializer, instance, marker).rows.map { it.key }.toSet())
        assertEquals(1, history.getUndoCount())

        history.undo()
        assertEquals(placed, instance.color())
        assertEquals(setOf(nameKey, materialKey, translationKey), view.state(serializer, instance, marker).rows.map { it.key }.toSet())
    }

    /**
     * Apply and Revert all, the human's path: Apply the crate's colour (the prefab file turns orange and the override goes away),
     * Undo (grey prefab, orange override again); then double-click the prefab, scale it in its stage, save, and the
     * Showcase crate follows while keeping its overrides. Play is refused while the stage is active.
     */
    @Test
    fun ShowcaseInstance_ApplyIsUndoableAndThePrefabOpensInAStage() {
        val instance = createShowcase("Stage")
        val marker = instance.getComponent<PrefabInstance>()!!
        val level = sceneManager.currentScene!!
        val prefabFile = File(dir, "Stage/Assets/${FeatureShowcase.PREFAB_FILE}")
        val store = PrefabStore(serializer)
        val history = UndoRedoManager(events, logger)
        PrefabActionHandler(events, history, serializer, sceneManager)
        val view = PrefabOverridesView()
        val asset = view.state(serializer, instance, marker).asset!!

        events.publish(PrefabAction.ApplyOverrides(instance, listOf(materialKey), asset))
        val applied = PrefabService(serializer).instantiate(store.load(prefabFile))
        assertEquals(FeatureShowcase.PREFAB_OVERRIDE_COLOR, applied.color(), "the prefab file did not take the colour")
        assertEquals(FeatureShowcase.PREFAB_OVERRIDE_COLOR, instance.color())
        assertEquals(setOf(nameKey, translationKey), view.state(serializer, instance, marker).rows.map { it.key }.toSet())
        assertEquals(1, history.getUndoCount())

        history.undo()
        assertEquals(Vector4f(0.55f, 0.55f, 0.55f, 1f), PrefabService(serializer).instantiate(store.load(prefabFile)).color())
        assertEquals(FeatureShowcase.PREFAB_OVERRIDE_COLOR, instance.color())
        assertEquals(setOf(nameKey, materialKey, translationKey), view.state(serializer, instance, marker).rows.map { it.key }.toSet())

        // Double-click in the Project window: the prefab opens in its own tab, once.
        events.publish(PrefabAction.OpenEditScene(prefabFile))
        val stage = sceneManager.currentScene!!
        assertEquals(prefabFile.nameWithoutExtension + PrefabStage.SUFFIX, stage.name)
        events.publish(PrefabAction.OpenEditScene(prefabFile))
        assertEquals(1, sceneManager.openScenes.count { it.prefabSource != null })

        // Play is refused on the stage.
        val playMode = PlayModeHandler(engine, history).also { it.init() }
        val started = mutableListOf<EngineAction.SetRuntimePlaying>()
        events.subscribe<EngineAction.SetRuntimePlaying> { started += it }
        events.publish(PlayModeAction.Play)
        playMode.update()
        assertTrue(started.isEmpty(), "Play started on a prefab stage")

        // Scale the prefab and save: the Showcase crate follows and keeps its name, colour and place.
        stage.prefabRoot!!.getComponent<Transform>()!!.scale.set(2f)
        assertTrue(sceneManager.saveScene(stage, File(dir, "Stage/Scenes").path))
        assertEquals(Vector3f(2f), instance.getComponent<Transform>()!!.scale)
        assertEquals(FeatureShowcase.PREFAB_OVERRIDE_COLOR, instance.color())
        assertEquals(FeatureShowcase.PREFAB_INSTANCE, instance.name)
        assertTrue(level.isDirty)
    }

    @Test
    fun PrefabInspectorStrings_AreTranslatedInEnglishAndFrench() {
        val en = StringTables.merged(File(Assets.Strings.EDITOR_STRINGS))
        val fr = StringTables.merged(File(Assets.Strings.EDITOR_STRINGS), "fr")
        val keys = listOf("inspector.prefab.overrides.none", "inspector.prefab.missing", "inspector.prefab.revert",
            "inspector.prefab.revert.tooltip", "component.PrefabInstance.overrides", "component.PrefabInstance.overrides.tooltip",
            "inspector.prefab.apply", "inspector.prefab.apply.tooltip", "inspector.prefab.apply_all", "inspector.prefab.apply_all.tooltip",
            "inspector.prefab.revert_all", "inspector.prefab.revert_all.tooltip", "inspector.prefab.stage",
            "inspector.prefab.stage.play_disabled", "error.prefab_apply.title", "error.prefab_apply.message")
        for (key in keys) {
            val english = checkNotNull(en.getProperty(key)) { "EN $key missing" }
            val french = checkNotNull(fr.getProperty(key)) { "FR $key missing" }
            assertNotEquals(english, french, "$key is not translated")
        }
    }
}
