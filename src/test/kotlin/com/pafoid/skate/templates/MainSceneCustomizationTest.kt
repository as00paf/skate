package com.pafoid.skate.templates

import com.pafoid.skate.editor.vcs.VcsAuthor
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.gameplay.camera.FollowCameraSettings
import com.pafoid.skate.engine.gameplay.skate.customize.BoardLookMaterials
import com.pafoid.skate.engine.gameplay.skate.customize.BoardLookMeshes
import com.pafoid.skate.engine.gameplay.skate.customize.SkateCustomization
import com.pafoid.skate.engine.gameplay.skate.customize.SkateCustomizationSystem
import com.pafoid.skate.engine.gameplay.skate.input.SkateControls
import com.pafoid.skate.engine.gameplay.skate.items.SkateItems
import com.pafoid.skate.engine.gameplay.skate.prefabs.SkateboardShape
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.InputSchemeTracker
import com.pafoid.skate.engine.ui.FrameLimiter
import com.pafoid.skate.engine.ui.FrameRateOption
import com.pafoid.skate.engine.ui.GameOptions
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.ui.PauseMenu
import com.pafoid.skate.engine.ui.PauseMenuSystem
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.gameSettingsFileIn
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class MainSceneCustomizationTest {

    private val dir: File = Files.createTempDirectory("gpl112-main").toFile()
    private val serializer = Serializer()
    private val logger = LoggerService().apply { consoleSink = { _, _ -> } }

    @AfterTest
    fun cleanUp() {
        SkateCustomization.reset()
        dir.deleteRecursively()
    }

    private fun hostOptions() = GameOptions().apply {
        register(FrameRateOption.option(FrameLimiter(), projectFps = 0))
        register(SkateControls.option())
        register(SkateControls.deviceOption(InputSchemeTracker()))
        FollowCameraSettings.options().forEach(::register)
        SkateCustomization.options().forEach(::register)
    }

    private fun newProject(): Pair<File, File> {
        val creator = ProjectCreator(serializer, author = { VcsAuthor("Test", "test@example.com") })
        val settings = NewProjectSettings(SkateGameTemplate.ID, copyEngineDefaults = false)
        val projectDir = creator.prepare("P_Skate", dir, settings).getOrThrow()
        val rig = DiskSceneRig(projectDir)
        val ctx = TemplateContext(projectDir, "P_Skate", NewProjectSettings(SkateGameTemplate.ID))
        val files = ProjectFiles(serializer, projectDir)
        val prefabs = PrefabsGenerator(rig.engine)
        prefabs.projectAssetsDir = ctx.assetsDir.absolutePath + File.separator
        val main = files.inProject { SkateGameTemplate.buildScenes(ctx, prefabs) }
            .single { it.name == SkateGameTemplate.SCENE_NAME }
            .also { TemplateScreens.addTo(it, SkateGameTemplate.screens) }
        val file = files.writeScene(ctx.scenesDir.also { it.mkdirs() }, main.name, main)
        return projectDir to file
    }

    private fun load(file: File): Scene =
        requireNotNull(serializer.decodeFile<Scene?>(FileKind.SCENE, file.readText())) { "scene did not decode" }
            .also { it.isRunning = true }

    private fun button(menu: PauseMenuSystem, name: String) =
        assertNotNull(PauseMenu.find(requireNotNull(menu.menu) { "menu closed" }, name), "row $name")
            .requireComponent<UIButtonComponent>()

    private fun worn(scene: Scene): Map<String, String> =
        skater(scene).requireComponent<EquipmentComponent>().equipped.mapValues { it.value.itemId }

    private fun skater(scene: Scene): GameObject =
        requireNotNull(scene.findFirstByName(SkateGameTemplate.SKATER_NAME)) { "no skater" }

    private fun board(scene: Scene): GameObject {
        val name = skater(scene).requireComponent<MountRiderComponent>().mountTargetName
        return requireNotNull(scene.findFirstByName(name)) { "no board $name" }
    }

    private fun lookChild(scene: Scene): GameObject? =
        board(scene).children.flatMap { it.children }.firstOrNull { it.name == SkateCustomizationSystem.LOOK_CHILD }

    @Test
    fun mainScene_CustomizeRowDressesTheSkaterAndRecoloursTheBoard_AndTheChoicesPersist() {
        val (projectDir, sceneFile) = newProject()
        val scene = load(sceneFile)
        val store = GameSettingsStore(gameSettingsFileIn(projectDir), logger)
        val system = SkateCustomizationSystem(EventSystem(logger), BoardLookMeshes.CPU_ONLY).also { it.init(scene) }
        system.update(1f / 60f)
        assertEquals(SkateItems.HAT, worn(scene)["HEAD"], "the template's skater wears the cap")
        assertNull(lookChild(scene))

        scene.isPaused = true
        val menu = PauseMenuSystem(setFrozen = {}, options = hostOptions(), settings = { store })
        menu.init(scene)
        menu.open()
        button(menu, PauseMenu.GROUP_PREFIX + SkateCustomization.GROUP).click()
        button(menu, PauseMenu.OPTION_PREFIX + "customize.head").click()
        button(menu, PauseMenu.OPTION_PREFIX + "customize.deck").click()
        repeat(2) { button(menu, PauseMenu.OPTION_PREFIX + "customize.wheels").click() }
        system.update(1f / 60f)

        assertFalse("HEAD" in worn(scene), "the cap is off")
        assertEquals(SkateItems.JACKET, worn(scene)[SkateGameTemplate.JACKET_SLOT], "the rest stays")
        val look = requireNotNull(lookChild(scene)) { "the board is not recoloured" }
        val overrides = look.requireComponent<RenderComponent>().materialOverrides
        assertEquals(SkateboardShape.Part.entries.map(BoardLookMaterials::nameOf).toSet(), overrides.keys)

        val saved = GameSettingsStore(store.file, logger).settings.options
        assertEquals("none", saved["customize.head"])
        assertEquals("blue", saved["customize.deck"])
        assertEquals("red", saved["customize.wheels"])

        SkateCustomization.reset()
        val next = load(sceneFile)
        val reopened = GameSettingsStore(store.file, logger)
        PauseMenuSystem(setFrozen = {}, options = hostOptions(), settings = { reopened }).init(next)
        val nextRun = SkateCustomizationSystem(EventSystem(logger), BoardLookMeshes.CPU_ONLY).also { it.init(next) }
        nextRun.update(1f / 60f)
        assertFalse("HEAD" in worn(next), "the next run starts without the cap")
        assertNotNull(lookChild(next), "the next run's board is recoloured")
    }
}

private inline fun <reified T : Component> GameObject.requireComponent(): T =
    requireNotNull(getComponent<T>()) { "$name has no ${T::class.simpleName}" }

private fun UIButtonComponent.click() = requireNotNull(onClick) { "the button has no onClick" }()
