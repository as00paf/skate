package com.pafoid.skate.templates

import com.pafoid.skate.editor.operations.HeadlessPlayEngine
import com.pafoid.skate.editor.operations.findProjectFile
import com.pafoid.skate.editor.project.ProjectFileReader
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.gameplay.achievements.AchievementDefinition
import com.pafoid.skate.engine.gameplay.achievements.AchievementUnlocked
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.ui.AchievementToast
import com.pafoid.skate.engine.ui.AmmoWidget
import com.pafoid.skate.engine.ui.CrosshairWidget
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UiFactory
import com.pafoid.skate.engine.ui.UiKind
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class GameUiSaveTest {
    private val dir = createTempDirectory("skate-ui-save").toFile()
    private val root = File(
        ProjectCreator(Serializer()).create(
            "Ui", dir, NewProjectSettings(template = FpsArenaTemplate.ID, copyEngineDefaults = false),
            PrefabsGenerator(Engine(), loadAssets = false),
        ).getOrThrow().projectPath,
    ).parentFile
    private val file = File(root, "Scenes/${FpsArenaTemplate.SCENE_NAME}.scene")
    private val player = HeadlessPlayEngine(ProjectFileReader.read(Serializer(), findProjectFile(root)))
    private val engine = player.engine.also { it.uiAuthoring = true }
    private val manager = engine.sceneManager

    @AfterEach
    fun cleanup() {
        player.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun frames(count: Int = FRAMES) = repeat(count) { engine.update(1f / 60f) }

    private fun save(scene: Scene): Map<String, List<JsonElement>> {
        assertTrue(manager.saveScene(scene, file.parentFile.path))
        manager.flushSaves()
        return uiComponents(file.readText())
    }

    private fun uiComponents(text: String): Map<String, List<JsonElement>> {
        val found = linkedMapOf<String, List<JsonElement>>()
        fun walk(node: JsonObject) {
            val ui = node["components"]?.jsonArray.orEmpty()
                .filter { it.jsonObject.getValue("type").jsonPrimitive.content.startsWith(UI_PACKAGE) }
            if (ui.isNotEmpty()) found[node.getValue("guid").jsonPrimitive.content] = ui
            node["children"]?.jsonArray?.forEach { walk(it.jsonObject) }
        }
        walk(Json.parseToJsonElement(text).jsonObject)
        return found
    }

    private fun assertSameUi(before: Map<String, List<JsonElement>>, after: Map<String, List<JsonElement>>) {
        assertEquals(before.keys, after.keys)
        assertEquals(emptyList<String>(), before.filter { (guid, ui) -> after[guid] != ui }.values.map { "$it" })
    }

    private fun GameObject.canvas() = requireComponent<UICanvasComponent>()

    private fun Scene.widget(tag: String) = findByTag(tag).single()

    private fun authorUi(scene: Scene) {
        val ammo = AmmoWidget.create()
        ammo.children.single { it.name == AmmoWidget.RELOAD_BAR }.requireComponent<UIElementComponent>().visible = true
        val screens = listOf(UiKind.INVENTORY_SCREEN, UiKind.CONTAINER_SCREEN).map(UiFactory::create)
        (listOf(ammo, CrosshairWidget.create()) + screens).forEach {
            it.canvas().visible = true
            scene.addChild(it)
        }
    }

    @Test
    fun EditorFrames_AndPlayWithStop_ChangeNoUiElementInTheFile() {
        val scene = manager.openScenes.single { it.name == FpsArenaTemplate.SCENE_NAME }
        manager.switchScene(scene)
        authorUi(scene)
        val authored = save(scene)

        frames()
        assertTrue(scene.widget(AmmoWidget.NAME).canvas().shown, "the editor shows the widget as authored")
        assertSameUi(authored, save(scene))

        val snapshot = ScenePlaySnapshot.capture(scene, engine.serializer)
        engine.runtimePlaying = true
        scene.isRunning = true
        frames()
        assertEquals(true, scene.widget(AmmoWidget.NAME).canvas().computedVisible, "the player holds a weapon")
        assertEquals(true, scene.widget(CrosshairWidget.NAME).canvas().computedVisible)
        engine.eventSystem.publish(AchievementUnlocked(AchievementDefinition("a", "a.title", "a.text")))

        engine.runtimePlaying = false
        val restored = snapshot.restore(manager, engine.serializer, scene)
        frames()
        assertFalse(restored.isRunning)
        assertTrue(restored.children.any { it.name == AchievementToast.NAME }, "the toast plays out after Stop")
        assertSameUi(authored, save(restored))
    }

    private companion object {
        const val FRAMES = 5
        const val UI_PACKAGE = "com.pafoid.skate.engine.ui."
    }
}
