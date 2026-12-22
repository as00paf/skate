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
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.FollowCameraSystem
import com.pafoid.skate.engine.gameplay.camera.FollowCameraSettings
import com.pafoid.skate.engine.gameplay.skate.customize.BoardLookMeshes
import com.pafoid.skate.engine.gameplay.skate.customize.LookPreviewSystem
import com.pafoid.skate.engine.gameplay.skate.customize.SkateCustomization
import com.pafoid.skate.engine.gameplay.skate.customize.SkateCustomizationSystem
import com.pafoid.skate.engine.gameplay.skate.input.SkateControls
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.InputSchemeTracker
import com.pafoid.skate.engine.ui.FrameLimiter
import com.pafoid.skate.engine.ui.FrameRateOption
import com.pafoid.skate.engine.ui.GameOptions
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.ui.PauseMenu
import com.pafoid.skate.engine.ui.PauseMenuSystem
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UiDirection
import com.pafoid.skate.engine.ui.UiInputFrame
import com.pafoid.skate.engine.ui.UiInputSystem
import com.pafoid.skate.engine.ui.UiLayoutSystem
import com.pafoid.skate.engine.ui.UiScreenSize
import com.pafoid.skate.engine.ui.UiTree
import com.pafoid.skate.engine.ui.gameSettingsFileIn
import org.joml.Vector3f
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

private const val DT = 1f / 60f
private const val MAX_ROWS = 14

class MainSceneSettingsScreensTest {

    private val dir: File = Files.createTempDirectory("gui57-main").toFile()
    private val serializer = Serializer()
    private val logger = LoggerService().apply { consoleSink = { _, _ -> } }

    @AfterTest
    fun cleanUp() {
        FollowCameraSettings.reset()
        SkateCustomization.reset()
        dir.deleteRecursively()
    }

    private fun options() = GameOptions().apply {
        register(FrameRateOption.option(FrameLimiter(), projectFps = 0))
        register(SkateControls.option())
        register(SkateControls.deviceOption(InputSchemeTracker()))
        FollowCameraSettings.options().forEach(::register)
        SkateCustomization.options().forEach(::register)
    }

    private fun newProject(): Pair<File, Scene> {
        val creator = ProjectCreator(serializer, author = { VcsAuthor("Test", "test@example.com") })
        val settings = NewProjectSettings(SkateGameTemplate.ID, copyEngineDefaults = false)
        val projectDir = creator.prepare("P_Skate", dir, settings).getOrThrow()
        val ctx = TemplateContext(projectDir, "P_Skate", settings)
        val files = ProjectFiles(serializer, projectDir)
        val prefabs = PrefabsGenerator(DiskSceneRig(projectDir).engine)
        prefabs.projectAssetsDir = ctx.assetsDir.absolutePath + File.separator
        val main = files.inProject { SkateGameTemplate.buildScenes(ctx, prefabs) }
            .single { it.name == SkateGameTemplate.SCENE_NAME }
            .also { TemplateScreens.addTo(it, SkateGameTemplate.screens) }
        val file = files.writeScene(ctx.scenesDir.also { it.mkdirs() }, main.name, main)
        val scene = serializer.decodeFile<Scene?>(FileKind.SCENE, file.readText())
        return projectDir to requireNotNull(scene) { "scene did not decode" }.also { it.isRunning = true }
    }

    private inner class Player(private val scene: Scene, store: GameSettingsStore) {
        private val size = UiScreenSize(1920, 1080)
        private val pause = PauseMenuSystem(
            setFrozen = { scene.isPaused = it },
            options = options(),
            settings = { store },
        )
        private val input = UiInputSystem { UiInputFrame() }.also { it.onPause = pause::open }
        private val layout = UiLayoutSystem(screen = { size })
        private val customization = SkateCustomizationSystem(EventSystem(logger), BoardLookMeshes.CPU_ONLY)
        private val camera = FollowCameraSystem()
        val cameras = CameraManager(EventSystem(logger))
        val preview = LookPreviewSystem(cameras) { pause.isOpen && pause.page == SkateCustomization.GROUP }

        val menu: GameObject get() = requireNotNull(pause.menu) { "MainScene has no pause menu" }
        val isOpen get() = pause.isOpen

        init {
            listOf(pause, customization, camera, cameras, preview).forEach { it.init(scene) }
            frame()
        }

        fun frame(f: UiInputFrame = UiInputFrame()) {
            pause.update(DT)
            layout.layoutCanvas(menu, size)
            input.process(listOf(menu), f)
            customization.update(DT)
            camera.update(DT)
            preview.update(DT)
        }

        fun start() {
            frame(UiInputFrame(pause = true))
            frame()
        }

        fun back() {
            frame(UiInputFrame(cancel = true))
            frame()
        }

        fun confirm() {
            frame(UiInputFrame(confirm = true))
            frame()
        }

        fun right(times: Int = 1) = repeat(times) { frame(UiInputFrame(navigate = setOf(UiDirection.RIGHT))) }

        fun resume() = pause.close()

        fun left() = frame(UiInputFrame(navigate = setOf(UiDirection.LEFT)))

        fun focused(): String? = UiTree.elements(menu).firstOrNull { it.element.focused }?.go?.name

        fun downTo(row: String) {
            repeat(MAX_ROWS) {
                if (focused() == row) return
                frame(UiInputFrame(navigate = setOf(UiDirection.DOWN)))
            }
            assertEquals(row, focused(), "the d-pad never reaches the row")
        }

        fun assertRowsOnScreen() {
            val canvas = menu.requireComponent<UICanvasComponent>()
            val panel = requireNotNull(PauseMenu.find(menu, PauseMenu.PANEL)) { "no panel" }
            panel.children.forEach { row ->
                val r = row.requireComponent<UIElementComponent>().rect
                assertTrue(r.y >= 0f && r.bottom <= canvas.height, "${row.name} $r is off screen")
            }
        }
    }

    @Test
    fun mainScene_TheCustomizeScreenFilmsTheSkaterFromTheFront_AndGivesTheFollowCameraBack() {
        val (projectDir, scene) = newProject()
        val player = Player(scene, GameSettingsStore(gameSettingsFileIn(projectDir), logger))
        val gameCamera = player.cameras.camera
        val gameTransform = player.cameras.transform
        val settings = FollowCameraSettings.current
        val pose = Vector3f(gameTransform.translation)
        val fov = gameCamera.fov
        fun assertGameCamera() {
            assertSame(gameCamera, player.cameras.camera)
            assertSame(gameTransform, player.cameras.transform)
            assertEquals(pose, gameTransform.translation)
            assertEquals(fov, gameCamera.fov)
            assertEquals(settings, FollowCameraSettings.current)
            assertNull(scene.findFirstByName(LookPreviewSystem.BOARD))
        }

        player.start()
        assertGameCamera()
        player.downTo(PauseMenu.GROUP_PREFIX + SkateCustomization.GROUP)
        player.confirm()
        assertTrue(scene.isPaused)
        assertSame(player.preview.camera, player.cameras.camera)
        val skater = scene.require(SkateGameTemplate.SKATER_NAME).requireComponent<Transform>()
        val eye = player.cameras.transform.translation
        assertTrue(skater.orientation.transform(Vector3f(0f, 0f, 1f)).dot(Vector3f(eye).sub(skater.translation)) > 2f)

        player.back()
        assertTrue(player.isOpen)
        assertGameCamera()

        player.confirm()
        assertSame(player.preview.camera, player.cameras.camera)
        player.resume()
        player.frame()
        assertFalse(player.isOpen)
        assertSame(gameCamera, player.cameras.camera)
        assertNull(scene.findFirstByName(LookPreviewSystem.BOARD))
    }

    @Test
    fun mainScene_EveryCustomizeRow_ChangesWhatThePreviewShows() {
        val (projectDir, scene) = newProject()
        val player = Player(scene, GameSettingsStore(gameSettingsFileIn(projectDir), logger))
        val skater = scene.require(SkateGameTemplate.SKATER_NAME)
        fun worn() = skater.requireComponent<EquipmentComponent>().equipped.mapValues { it.value.itemId }
        fun board() = scene.require(LookPreviewSystem.BOARD).requireComponent<RenderComponent>()
            .materialOverrides.mapValues { it.value.baseColor }
        player.start()
        player.downTo(PauseMenu.GROUP_PREFIX + SkateCustomization.GROUP)
        player.confirm()

        SkateCustomization.OPTION_IDS.forEach { id ->
            player.downTo(PauseMenu.OPTION_PREFIX + id)
            val before = worn() to board()
            player.right()
            player.frame()
            assertNotEquals(before, worn() to board(), "$id changes nothing in the preview")
        }
    }

    @Test
    fun mainScene_WithOnlyTheGamepad_ThePlayerChangesCameraOutfitAndBoard_AndTheChoicesAreSaved() {
        val (projectDir, scene) = newProject()
        val store = GameSettingsStore(gameSettingsFileIn(projectDir), logger)
        val follow = scene.require(PrefabsGenerator.CAMERA_THIRD_PERSON).requireComponent<FollowCameraComponent>()
        val skater = scene.require(SkateGameTemplate.SKATER_NAME)
        val board = scene.require(skater.requireComponent<MountRiderComponent>().mountTargetName)
        val player = Player(scene, store)
        val arm = follow.state.armLength

        player.start()
        player.assertRowsOnScreen()
        player.downTo(PauseMenu.GROUP_PREFIX + FollowCameraSettings.GROUP)
        player.confirm()
        player.assertRowsOnScreen()
        assertEquals(PauseMenu.OPTION_PREFIX + FollowCameraSettings.DISTANCE_OPTION_ID, player.focused())
        player.left()
        player.frame()
        assertEquals(arm * 0.75f, follow.state.armLength, 1e-3f)

        player.back()
        assertEquals(PauseMenu.GROUP_PREFIX + FollowCameraSettings.GROUP, player.focused())
        player.downTo(PauseMenu.GROUP_PREFIX + SkateCustomization.GROUP)
        player.confirm()
        player.assertRowsOnScreen()
        player.right()
        player.downTo(PauseMenu.OPTION_PREFIX + "customize.wheels")
        player.right(2)
        player.frame()
        assertFalse(SkateCustomization.HEAD_SLOT in skater.requireComponent<EquipmentComponent>().equipped)
        assertNotNull(board.lookChild(), "the board is not recoloured")

        val saved = GameSettingsStore(store.file, logger).settings.options
        assertEquals("near", saved[FollowCameraSettings.DISTANCE_OPTION_ID])
        assertEquals("none", saved["customize.head"])
        assertEquals("red", saved["customize.wheels"])

        player.downTo(PauseMenu.RESET)
        player.confirm()
        assertTrue(SkateCustomization.HEAD_SLOT in skater.requireComponent<EquipmentComponent>().equipped)
        assertEquals("near", store.settings.options[FollowCameraSettings.DISTANCE_OPTION_ID], "only this screen resets")

        player.back()
        player.back()
        assertFalse(player.isOpen)
    }
}

private fun Scene.require(name: String): GameObject = requireNotNull(findFirstByName(name)) { "no $name" }

private fun GameObject.lookChild(): GameObject? =
    children.flatMap { it.children }.firstOrNull { it.name == SkateCustomizationSystem.LOOK_CHILD }

private inline fun <reified T : Component> GameObject.requireComponent(): T =
    requireNotNull(getComponent<T>()) { "$name has no ${T::class.simpleName}" }
