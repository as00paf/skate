package com.pafoid.skate.engine.gameplay.camera

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.defaults.EngineRoot
import com.pafoid.skate.engine.assets.strings.StringTables
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.FollowCameraSystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.GameOptions
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.ui.PauseMenu
import com.pafoid.skate.engine.ui.PauseMenuSystem
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UiFactory
import com.pafoid.skate.engine.ui.UiKind
import com.pafoid.skate.engine.ui.gameSettingsFileIn
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

/** The camera settings as pause menu options: applied, saved, reloaded and shown to the follow camera. */
class FollowCameraSettingsTest {

    private val dir: File = createTempDirectory("gpl111").toFile()
    private val logger = LoggerService().apply { consoleSink = { _, _ -> } }
    private val store = GameSettingsStore(gameSettingsFileIn(dir), logger)

    @AfterEach
    fun cleanup() {
        FollowCameraSettings.reset()
        dir.deleteRecursively()
    }

    private fun options() = GameOptions().apply { FollowCameraSettings.options().forEach(::register) }

    private fun option(id: String) = FollowCameraSettings.options().single { it.id == id }

    private fun level(withCamera: Boolean = true) = Scene("MainScene").apply {
        isRunning = true
        addChild(UiFactory.create(UiKind.PAUSE_MENU))
        addChild(GameObject("Skater").addComponent(Transform()))
        if (withCamera) {
            val follow = FollowCameraComponent(targetName = "Skater", followSharpness = 1000f, autoAlign = false)
            val lens = CameraComponent(fov = 45f)
            addChild(GameObject("Camera").addComponent(lens).addComponent(Transform()).addComponent(follow))
        }
    }

    private fun menu(scene: Scene = level()) =
        PauseMenuSystem(setFrozen = {}, options = options(), settings = { store }).also { it.init(scene) }

    private fun button(menu: PauseMenuSystem, name: String) =
        requireNotNull(PauseMenu.find(requireNotNull(menu.menu) { "menu closed" }, name)) { "no row $name" }
            .requireComponent<UIButtonComponent>()

    @Test
    fun eachOption_AppliesItsChoice_AndUnknownIdsGiveTheDefault() {
        option(FollowCameraSettings.DISTANCE_OPTION_ID).apply("farther")
        option(FollowCameraSettings.HEIGHT_OPTION_ID).apply("high")
        option(FollowCameraSettings.FOV_OPTION_ID).apply("90")
        option(FollowCameraSettings.INVERT_OPTION_ID).apply("y")
        assertEquals(CameraSettings(1.6f, 0.4f, 90f, invertX = false, invertY = true), FollowCameraSettings.current)

        option(FollowCameraSettings.FOV_OPTION_ID).apply("gone")
        option(FollowCameraSettings.INVERT_OPTION_ID).apply("both")
        assertEquals(null, FollowCameraSettings.current.fov)
        assertTrue(FollowCameraSettings.current.invertX && FollowCameraSettings.current.invertY)
    }

    @Test
    fun theDefaults_AreTheAuthoredCamera() {
        FollowCameraSettings.options().forEach { it.apply(it.default) }
        assertEquals(CameraSettings.DEFAULT, FollowCameraSettings.current)
    }

    @Test
    fun theOptions_ShowOnlyOverAFollowCamera_AsOneCameraGroup() {
        val opts = FollowCameraSettings.options()
        assertTrue(opts.all { it.shownIn(level()) && it.group == FollowCameraSettings.GROUP })
        assertFalse(opts.any { it.shownIn(level(withCamera = false)) })
    }

    @Test
    fun pauseMenu_CameraPageCyclesASetting_SavesIt_AndTheNextRunLoadsIt() {
        val first = menu()
        button(first, PauseMenu.GROUP_PREFIX + FollowCameraSettings.GROUP).click()
        val distance = button(first, PauseMenu.OPTION_PREFIX + FollowCameraSettings.DISTANCE_OPTION_ID)
        distance.click()

        assertEquals(1.3f, FollowCameraSettings.current.distanceScale)
        assertEquals("camera.distance.far", distance.labelKey)
        val saved = GameSettingsStore(store.file, logger).settings.options
        assertEquals("far", saved[FollowCameraSettings.DISTANCE_OPTION_ID], "saved to disk")

        FollowCameraSettings.reset()
        menu()
        assertEquals(1.3f, FollowCameraSettings.current.distanceScale)
    }

    @Test
    fun aChoiceMadeBehindThePausedMenu_MovesTheCameraAtOnce_AndSetsItsFov() {
        val scene = level()
        val system = FollowCameraSystem()
        system.init(scene)
        val camera = requireNotNull(scene.findFirstByName("Camera")) { "no Camera" }
        val follow = camera.requireComponent<FollowCameraComponent>()
        system.update(1f / 60f)
        assertEquals(4f, follow.state.armLength, 1e-4f)

        scene.isPaused = true
        val menu = menu(scene)
        menu.openPage(FollowCameraSettings.GROUP)
        button(menu, PauseMenu.OPTION_PREFIX + FollowCameraSettings.DISTANCE_OPTION_ID).click()
        repeat(2) { button(menu, PauseMenu.OPTION_PREFIX + FollowCameraSettings.FOV_OPTION_ID).click() }
        system.update(1f / 60f)

        assertEquals(5.2f, follow.state.armLength, 1e-4f)
        val position = camera.requireComponent<Transform>().translation
        assertEquals(5.2f, position.distance(Vector3f(follow.state.pivot)), 1e-3f)
        assertEquals(75f, camera.requireComponent<CameraComponent>().fov)

        button(menu, PauseMenu.OPTION_PREFIX + FollowCameraSettings.FOV_OPTION_ID).click()
        button(menu, PauseMenu.OPTION_PREFIX + FollowCameraSettings.FOV_OPTION_ID).click()
        system.update(1f / 60f)
        assertEquals(45f, camera.requireComponent<CameraComponent>().fov, "back to the authored FOV")
    }

    @Test
    fun editMode_KeepsTheAuthoredCamera() {
        FollowCameraSettings.options().first { it.id == FollowCameraSettings.FOV_OPTION_ID }.apply("60")
        val scene = level().apply { isRunning = false }
        val system = FollowCameraSystem()
        system.init(scene)
        system.update(1f / 60f)
        val camera = requireNotNull(scene.findFirstByName("Camera")) { "no Camera" }
        assertEquals(45f, camera.requireComponent<CameraComponent>().fov)
    }

    @Test
    fun everyLabel_IsInTheEngineTables_InEnglishAndFrench() {
        val tables = File(EngineRoot.dir, Assets.Strings.GAME_STRINGS)
        val keys = FollowCameraSettings.options().flatMap { o -> o.values.map(o.labelKey) } +
            "pause.group.${FollowCameraSettings.GROUP}" + "pause.back"
        val english = StringTables.merged(tables).stringPropertyNames()
        val french = tables.listFiles { f -> f.name.endsWith("_fr.properties") }.orEmpty()
            .flatMapTo(HashSet()) { StringTables.read(it).stringPropertyNames() }

        assertEquals(emptyList<String>(), keys.filterNot { it in english }, "missing in English")
        assertEquals(emptyList<String>(), keys.filterNot { it in french }, "missing in French")
    }
}

private inline fun <reified T : Component> GameObject.requireComponent(): T =
    requireNotNull(getComponent<T>()) { "$name has no ${T::class.simpleName}" }

private fun UIButtonComponent.click() = requireNotNull(onClick) { "the button has no onClick" }()
