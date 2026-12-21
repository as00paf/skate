package com.pafoid.skate.templates

import com.pafoid.skate.editor.vcs.VcsAuthor
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.FollowCameraSystem
import com.pafoid.skate.engine.gameplay.camera.FollowCameraSettings
import com.pafoid.skate.engine.gameplay.skate.input.SkateControls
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
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull

/**
 * Camera settings in a new Skate project's MainScene, saved and read back: the pause menu's Camera row opens the camera
 * settings, a choice moves the third-person camera behind the paused menu, and the choice is saved for the next run.
 */
class MainSceneCameraSettingsTest {

    private val dir: File = Files.createTempDirectory("gpl111-main").toFile()
    private val serializer = Serializer()
    private val logger = LoggerService().apply { consoleSink = { _, _ -> } }

    @AfterTest
    fun cleanUp() {
        FollowCameraSettings.reset()
        dir.deleteRecursively()
    }

    /** The options the hosts register (EngineWiring's frame rate, then SkateFeature's). */
    private fun hostOptions() = GameOptions().apply {
        register(FrameRateOption.option(FrameLimiter(), projectFps = 0))
        register(SkateControls.option())
        register(SkateControls.deviceOption(InputSchemeTracker()))
        FollowCameraSettings.options().forEach(::register)
    }

    /** A new Skate project: its settings file, and its MainScene built as New Project builds it, saved and decoded. */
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
        serializer.decodeFile<Scene?>(FileKind.SCENE, file.readText())!!.also { it.isRunning = true }

    private fun button(menu: PauseMenuSystem, name: String) =
        assertNotNull(PauseMenu.find(menu.menu!!, name), "row $name").getComponent<UIButtonComponent>()!!

    @Test
    fun mainScene_CameraRowOpensTheSettings_AChoiceMovesTheCamera_AndIsSaved() {
        val (projectDir, sceneFile) = newProject()
        val scene = load(sceneFile)
        val store = GameSettingsStore(gameSettingsFileIn(projectDir), logger)
        val camera = scene.findFirstByName(PrefabsGenerator.CAMERA_THIRD_PERSON)!!
        val follow = camera.getComponent<FollowCameraComponent>()!!
        val authoredFov = camera.getComponent<CameraComponent>()!!.fov
        val system = FollowCameraSystem().also { it.init(scene) }
        system.update(1f / 60f)
        val arm = follow.state.armLength

        scene.isPaused = true
        val menu = PauseMenuSystem(setFrozen = {}, options = hostOptions(), settings = { store })
        menu.init(scene)
        menu.open()
        button(menu, PauseMenu.GROUP_PREFIX + FollowCameraSettings.GROUP).onClick!!()
        button(menu, PauseMenu.OPTION_PREFIX + FollowCameraSettings.DISTANCE_OPTION_ID).onClick!!() // Far
        button(menu, PauseMenu.OPTION_PREFIX + FollowCameraSettings.FOV_OPTION_ID).onClick!!() // 60
        button(menu, PauseMenu.OPTION_PREFIX + FollowCameraSettings.INVERT_OPTION_ID).onClick!!() // Vertical
        system.update(1f / 60f)

        assertEquals(arm * 1.3f, follow.state.armLength, 1e-3f)
        val position = camera.getComponent<Transform>()!!.translation
        assertEquals(arm * 1.3f, position.distance(follow.state.pivot), 1e-2f)
        assertEquals(60f, camera.getComponent<CameraComponent>()!!.fov)

        val saved = GameSettingsStore(store.file, logger).settings.options
        assertEquals("far", saved[FollowCameraSettings.DISTANCE_OPTION_ID])
        assertEquals("60", saved[FollowCameraSettings.FOV_OPTION_ID])
        assertEquals("y", saved[FollowCameraSettings.INVERT_OPTION_ID])

        // The next run: a fresh scene load applies the saved choices before the first frame.
        FollowCameraSettings.reset()
        val reopened = GameSettingsStore(store.file, logger)
        PauseMenuSystem(setFrozen = {}, options = hostOptions(), settings = { reopened }).init(load(sceneFile))
        assertEquals(1.3f, FollowCameraSettings.current.distanceScale)
        assertEquals(60f, FollowCameraSettings.current.fov)
        assertEquals(true, FollowCameraSettings.current.invertY)
        assertNotEquals(60f, authoredFov, "the scene's own FOV must differ for the FOV check to mean anything")
    }
}
