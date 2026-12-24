package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.ImGuiStyleManager
import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.keyStrings
import com.pafoid.skate.editor.imgui.theme.ThemeLibrary
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.settings.AppearanceSettings
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.actions.PlayRequest
import com.pafoid.skate.editor.ui.handlers.PlayModeHandler
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.assets.strings.StringTables
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.prefab.PrefabInstance
import com.pafoid.skate.engine.ecs.prefab.PrefabOverrideKey
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.ecs.prefab.PrefabStage
import com.pafoid.skate.engine.events.EngineAction
import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.templates.showcase.FeatureShowcase
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class PrefabOverridesShowcaseTest {
    @AfterEach
    fun resetEditorViews() = EditorViews.reset()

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

    private val strings = keyStrings(requested)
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

    private fun openShowcase(name: String = "P"): GameObject {
        every { engine.prefabsGenerator } returns PrefabsGenerator(engine)
        // A copy of the JVM's one showcase project: these tests change the project, never the shared one.
        val projectFile = SharedShowcaseProject.copyTo(File(dir, name))
        assertTrue(ProjectManager(engine).openProjectFile(projectFile), "could not open the showcase copy")
        return sceneManager.currentScene.orFail().getAllChildren().single { it.name == FeatureShowcase.PREFAB_INSTANCE }
    }

    private fun GameObject.color(): Vector4f = requireComponent<RenderComponent>().material.orFail().baseColor

    private fun drawInspector(marker: PrefabInstance) {
        ImGuiStyleManager.library = ThemeLibrary.load(File(Assets.Themes.DIR))
        MImGui.strings = strings
        ImGuiTestHarness.use(themes = false, theme = "dark", asserts = asserts) {
            repeat(2) {
                ImGuiTestHarness.windowFrame("Properties##prefab_instance") {
                    marker.imgui(engine)
                }
            }
        }
    }

    @Test
    fun ShowcaseInstance_InspectorListsItsOverridesAndRevertIsUndoable() {
        val instance = openShowcase()
        val marker = instance.requireComponent<PrefabInstance>()
        assertTrue(File(dir, "P/Assets/${FeatureShowcase.PREFAB_FILE}").isFile, "the showcase prefab file was not written")

        val view = PrefabOverridesView()
        val state = view.state(serializer, instance, marker)
        assertNotNull(state.asset, "prefab '${marker.prefabId}' not found in the created project")
        assertEquals(setOf(nameKey, materialKey, translationKey), state.rows.map { it.key }.toSet(), state.rows.joinToString { "${it.key}=${it.value}" })
        assertTrue(state.rows.any { it.label == "RenderComponent › material" })

        drawInspector(marker)
        assertTrue(asserts.isEmpty(), "ImGui asserts: $asserts")
        assertTrue(listOf("component.PrefabInstance.overrides", "inspector.prefab.revert", "inspector.prefab.apply",
            "inspector.prefab.apply_all", "inspector.prefab.revert_all").all { it in requested }, "$requested")

        val history = UndoRedoManager(events, logger)
        EditorViews.session = EditorSession(engine, mockk(relaxed = true), history)
        val placed = Vector4f(instance.color())
        val loadsBefore = modelLoads
        PrefabOverrideEdits.revert(instance, listOf(materialKey), state.asset.orFail())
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

    @Test
    fun ShowcaseInstance_ApplyIsUndoableAndThePrefabOpensInAStage() {
        val instance = openShowcase("Stage")
        val marker = instance.requireComponent<PrefabInstance>()
        val level = sceneManager.currentScene.orFail()
        val prefabFile = File(dir, "Stage/Assets/${FeatureShowcase.PREFAB_FILE}")
        val store = PrefabStore(serializer)
        val history = UndoRedoManager(events, logger)
        EditorViews.session = EditorSession(engine, mockk(relaxed = true), history)
        val view = PrefabOverridesView()
        val asset = view.state(serializer, instance, marker).asset.orFail()

        PrefabOverrideEdits.apply(instance, listOf(materialKey), asset)
        val applied = PrefabService(serializer).instantiate(store.load(prefabFile))
        assertEquals(FeatureShowcase.PREFAB_OVERRIDE_COLOR, applied.color(), "the prefab file did not take the colour")
        assertEquals(FeatureShowcase.PREFAB_OVERRIDE_COLOR, instance.color())
        assertEquals(setOf(nameKey, translationKey), view.state(serializer, instance, marker).rows.map { it.key }.toSet())
        assertEquals(1, history.getUndoCount())

        history.undo()
        assertEquals(Vector4f(0.55f, 0.55f, 0.55f, 1f), PrefabService(serializer).instantiate(store.load(prefabFile)).color())
        assertEquals(FeatureShowcase.PREFAB_OVERRIDE_COLOR, instance.color())
        assertEquals(setOf(nameKey, materialKey, translationKey), view.state(serializer, instance, marker).rows.map { it.key }.toSet())

        sceneManager.openPrefab(prefabFile)
        val stage = sceneManager.currentScene.orFail()
        assertEquals(prefabFile.nameWithoutExtension + PrefabStage.SUFFIX, stage.name)
        sceneManager.openPrefab(prefabFile)
        assertEquals(1, sceneManager.openScenes.count { it.prefabSource != null })

        val playMode = PlayModeHandler(engine, history).also { it.init() }
        val started = mutableListOf<EngineAction.SetRuntimePlaying>()
        events.subscribe<EngineAction.SetRuntimePlaying> { started += it }
        playMode.request(PlayRequest.Play)
        playMode.update()
        assertTrue(started.isEmpty(), "Play started on a prefab stage")

        stage.prefabRoot.orFail().requireComponent<Transform>().scale.set(2f)
        assertTrue(sceneManager.saveScene(stage, File(dir, "Stage/Scenes").path))
        assertEquals(Vector3f(2f), instance.requireComponent<Transform>().scale)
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
