package com.pafoid.skate.engine.gameplay.camera

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.defaults.EngineRoot
import com.pafoid.skate.engine.assets.strings.StringTables
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.FirstPersonCameraComponent
import com.pafoid.skate.engine.gameplay.BuiltInFeatures
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.GameOptions
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.ui.PauseMenu
import com.pafoid.skate.engine.ui.PauseMenuSystem
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UiFactory
import com.pafoid.skate.engine.ui.UiKind
import com.pafoid.skate.engine.ui.gameSettingsFileIn
import org.joml.Vector2f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class FirstPersonLookTest {
    private val dir: File = createTempDirectory("look-options").toFile()
    private val logger = LoggerService().apply { consoleSink = { _, _ -> } }

    @AfterEach
    fun cleanup() {
        FirstPersonLook.reset()
        dir.deleteRecursively()
    }

    private fun level(camera: FirstPersonCameraComponent? = FirstPersonCameraComponent()) = Scene("Arena").apply {
        isRunning = true
        addChild(UiFactory.create(UiKind.PAUSE_MENU))
        camera?.let { addChild(GameObject("Camera").addComponent(it)) }
    }

    /** A game started on the settings saved in [dir]. */
    private fun start(): PauseMenuSystem {
        val options = GameOptions().apply { FirstPersonLook.options().forEach(::register) }
        val store = GameSettingsStore(gameSettingsFileIn(dir), logger)
        return PauseMenuSystem(setFrozen = {}, options = options, settings = { store }).also { it.init(level()) }
    }

    private fun PauseMenuSystem.click(row: String) {
        val button = requireNotNull(PauseMenu.find(requireNotNull(menu) { "menu closed" }, row)) { "no row $row" }
        requireNotNull(button.getComponent<UIButtonComponent>()?.onClick) { "$row is no button" }()
    }

    @Test
    fun LookOptions_ChangedInThePauseMenu_ScaleTheLook_AndSurviveARestart() {
        val menu = start()
        menu.click(PauseMenu.GROUP_PREFIX + FollowCameraSettings.GROUP)
        menu.click(PauseMenu.OPTION_PREFIX + FirstPersonLook.MOUSE_OPTION_ID)
        menu.click(PauseMenu.OPTION_PREFIX + FirstPersonLook.INVERT_STICK_OPTION_ID)
        val chosen = LookSettings(mouse = 1.25f, invertStick = true)
        assertEquals(chosen, FirstPersonLook.current)
        assertEquals(Vector2f(10f, 10f), FirstPersonLook.current.scaled(Vector2f(8f, 8f), Vector2f(8f, 8f)))

        FirstPersonLook.reset()
        start()
        assertEquals(chosen, FirstPersonLook.current)
    }

    @Test
    fun Scaled_MouseAndStickKeepTheirOwnSettings() {
        val settings = LookSettings(mouse = 2f, stick = 0.5f, invertStick = true)
        val look = settings.scaled(Vector2f(3f, 5f), mouseLook = Vector2f(1f, 1f))
        assertEquals(Vector2f(2f + 1f, 2f - 2f), look)
    }

    @Test
    fun LookOptions_UnknownValuesGiveTheDefault() {
        FirstPersonLook.options().forEach { it.apply("gone") }
        assertEquals(LookSettings.DEFAULT, FirstPersonLook.current)
    }

    @Test
    fun LookOptions_ShowOnlyOverACameraThatLooks() {
        fun shown(camera: FirstPersonCameraComponent?) = FirstPersonLook.options().map { it.shownIn(level(camera)) }
        assertTrue(shown(FirstPersonCameraComponent()).all { it })
        assertFalse(shown(FirstPersonCameraComponent(look = false)).any { it })
        assertFalse(shown(null).any { it })
    }

    @Test
    fun FirstPersonFeature_IsAnEngineService() {
        assertEquals(1, BuiltInFeatures.all.count { it is FirstPersonFeature })
    }

    @Test
    fun LookOptions_EveryLabelIsInEnglishAndFrench() {
        val tables = File(EngineRoot.dir, Assets.Strings.GAME_STRINGS)
        val keys = FirstPersonLook.options().flatMap { o -> o.values.map(o.labelKey) }
        val english = StringTables.merged(tables).stringPropertyNames()
        val french = tables.listFiles { f -> f.name.endsWith("_fr.properties") }.orEmpty()
            .flatMapTo(HashSet()) { StringTables.read(it).stringPropertyNames() }
        assertEquals(emptyList<String>(), keys.filterNot { it in english && it in french })
    }
}
