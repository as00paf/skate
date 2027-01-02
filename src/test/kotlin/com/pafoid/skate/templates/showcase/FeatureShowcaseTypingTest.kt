package com.pafoid.skate.templates.showcase

import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.ScenePlayer
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.components.FreeFlyCameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.config.EnvironmentPreset
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.gameplay.achievements.AchievementSet
import com.pafoid.skate.engine.gameplay.camera.TakeControl
import com.pafoid.skate.engine.gameplay.combat.Combat
import com.pafoid.skate.engine.gameplay.replay.ReplayActions
import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionDefinition
import com.pafoid.skate.engine.input.ActionOrigin
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.KeyAction
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.listeners.KeyListener
import com.pafoid.skate.engine.input.listeners.MouseListener
import com.pafoid.skate.engine.render.clouds.CloudLayerComponent
import com.pafoid.skate.engine.render.text.WorldTextComponent
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.ui.FrameRateOption
import com.pafoid.skate.engine.ui.InventoryScreen
import com.pafoid.skate.engine.ui.PauseMenu
import com.pafoid.skate.engine.ui.PauseMenuComponent
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.engine.ui.UITextInputComponent
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.Instructions
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.joml.Vector3f
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import kotlin.io.path.createTempDirectory

private const val LOBBY = "showcase.online.phase.lobby"
private const val COUNTDOWN = "showcase.online.phase.countdown"
private const val KEY_FRAMES = 4
private const val MAX_FRAMES = 600
private const val KEY_PAGE_DOWN = 267
private const val KEY_HOME = 268
private val FREE_FLY_KEYS = setOf(Keys.W, Keys.A, Keys.S, Keys.D, Keys.E, Keys.Q, Keys.LEFT_SHIFT)

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class FeatureShowcaseTypingTest {
    private val dir = createTempDirectory("skate-showcase-typing").toFile()
    private val session = emptyHeadlessEditorSession { _, _ -> }

    @BeforeAll
    fun create() {
        val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
            put("name", "ShowcaseTyping")
            put("folder", dir.path)
            put("template", FeatureShowcaseTemplate.ID)
            put("copyEngineDefaults", false)
        })
        assertTrue(created is OpResult.Ok, "$created")
    }

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private class Game(val scene: Scene, val keys: KeyListener, val mouse: MouseListener) {
        val camera: Transform = scene.getAllChildren()
            .first { it.getComponent<FreeFlyCameraComponent>() != null }.requireComponent()
        val phase: String get() = named(FeatureShowcase.ONLINE_PHASE).requireComponent<UITextComponent>().key
        val name: String get() = named(FeatureShowcase.ONLINE_NAME).requireComponent<UITextInputComponent>().text

        fun named(name: String): GameObject = scene.getAllChildren().first { it.name == name }

        fun openPanel() {
            named(FeatureShowcase.ONLINE_CANVAS).requireComponent<UICanvasComponent>().visible = true
        }

        fun focus(name: String) = named(name).requireComponent<UIElementComponent>().requestFocus()

        fun press(key: Char) {
            keys.keyCallback(0L, key.code, 0, KeyAction.PRESS, 0)
            keys.charCallback(0L, key.code)
        }

        fun release(key: Char) = keys.keyCallback(0L, key.code, 0, KeyAction.RELEASE, 0)

        val settingsShown: Boolean
            get() = named(ShowcaseSettings.CANVAS).requireComponent<UICanvasComponent>().shown
        val pauseMenuShown: Boolean
            get() = scene.getAllChildren().first { it.getComponent<PauseMenuComponent>() != null }
                .requireComponent<UICanvasComponent>().shown

        val lit: List<String>
            get() = scene.getAllChildren().filter {
                it.getComponent<UIButtonComponent>()?.hovered == true ||
                    it.getComponent<UIElementComponent>()?.focused == true
            }.map { it.name }

        fun hold(down: Boolean) =
            mouse.mouseButtonCallback(0L, 0, if (down) KeyAction.PRESS else KeyAction.RELEASE, 0)

        fun point(button: String, across: Float = 0.5f) {
            val canvas = generateSequence(named(button)) { it.parent }
                .firstNotNullOf { it.getComponent<UICanvasComponent>() }
            val rect = named(button).requireComponent<UIElementComponent>().rect
            val view = mouse.viewRect
            val x = (rect.x + rect.w * across) * canvas.scale / mouse.targetWidth
            val y = (rect.y + rect.h / 2f) * canvas.scale / mouse.targetHeight
            mouse.mousePosCallback(0L, (view.x + x * view.width).toDouble(), (view.y + y * view.height).toDouble())
        }

        fun text(name: String): String =
            named(name).requireComponent<UITextComponent>().let { (listOf(it.key) + it.args).joinToString("|") }
    }

    private fun play(script: suspend SequenceScope<Unit>.(Game) -> Unit) {
        val serializer = session.engine.serializer
        val snapshot = ScenePlaySnapshot.capture(session.scene(FeatureShowcaseTemplate.SCENE_NAME), serializer)
        val host = session.playEngine()
        var finished = false
        host.play(FeatureShowcaseTemplate.SCENE_NAME, snapshot) { world ->
            var steps: Iterator<Unit>? = null
            ScenePlayer(1f / 60f).play(world, frames = MAX_FRAMES) { frame ->
                if (frame == 0) return@play
                val running = steps ?: sequence {
                    val scene = requireNotNull(host.engine.sceneManager.currentScene)
                    script(Game(scene, host.engine.inputProvider.keyListener, host.engine.inputProvider.mouseListener))
                }.iterator().also { steps = it }
                if (running.hasNext()) running.next() else finished = true
            }
        }
        assertTrue(finished, "the script ran to its end")
    }

    private suspend fun SequenceScope<Unit>.frames(count: Int) = repeat(count) { yield(Unit) }

    private suspend fun SequenceScope<Unit>.click(game: Game, button: String) {
        game.point(button)
        frames(2)
        game.hold(true)
        frames(3)
        game.hold(false)
        frames(3)
    }

    private suspend fun SequenceScope<Unit>.type(game: Game, text: String) = text.forEach { key ->
        game.press(key)
        frames(KEY_FRAMES)
        game.release(key)
        frames(1)
    }

    private suspend fun SequenceScope<Unit>.tap(game: Game, vararg pressed: Int) = pressed.forEach { key ->
        game.keys.keyCallback(0L, key, 0, KeyAction.PRESS, 0)
        frames(KEY_FRAMES)
        game.keys.keyCallback(0L, key, 0, KeyAction.RELEASE, 0)
        frames(2)
    }

    private fun ActionDefinition.defaultKeys() = defaults.filterIsInstance<ActionBinding.Key>().map { it.key }

    private fun ActionDefinition.readWith(other: ActionDefinition) =
        context == other.context || (context == InputContext.GAMEPLAY && other.context == InputContext.UI)

    private fun keyClashes(all: List<ActionDefinition>): List<String> =
        all.filter { it.origin == ActionOrigin.PROJECT }.flatMap { own ->
            own.defaultKeys().flatMap { key ->
                val others = all.filter { it.id != own.id && own.readWith(it) && key in it.defaultKeys() }.map { it.id }
                val flies = own.context == InputContext.GAMEPLAY && key in FREE_FLY_KEYS
                (if (flies) others + "free-fly" else others).map { "${Keys.nameOf(key)}: ${own.id} and $it" }
            }
        }

    @Test
    fun DefaultKeys_OfTheProject_HaveOneJobEach_AmongThemselvesAndWithTheEngines() = play {
        frames(2)
        val input = requireNotNull(session.playEngine().engine.systemManager.getSystem<InputSystem>())
        val all = input.actionMap.definitions()
        val engine = all.filter { it.origin != ActionOrigin.PROJECT }.map { it.id }
        val expected = setOf(
            ReplayActions.TOGGLE, TakeControl.ACTION, InventoryScreen.ACTION, Combat.MELEE, Combat.RANGED, Combat.AREA,
        )
        assertEquals(emptySet<String>(), expected - engine.toSet(), "the engine's actions are defined in Play")
        assertEquals(emptyList<String>(), keyClashes(all))
    }

    @Test
    fun CloudButtons_OpenWithTheArea_EaseToThePreset_AndHideWithAnotherArea() = play { game ->
        val clouds = game.scene.requireComponent<CloudLayerComponent>()
        val panel = game.named(ShowcaseClouds.CANVAS).requireComponent<UICanvasComponent>()
        frames(2)
        assertEquals("showcase.clouds.status|30|1.0", game.text(ShowcaseClouds.STATUS))

        click(game, FeatureShowcase.focusButtonName(ShowcaseClouds.AREA))
        assertTrue(panel.visible, "the Clouds button opens the panel")
        click(game, ShowcaseClouds.buttonName(EnvironmentPreset.CLOUDY))
        frames(60)
        assertTrue(clouds.coverage > 0.3f && clouds.coverage < 0.75f, "on the way: ${clouds.coverage}")
        assertTrue(game.text(ShowcaseClouds.STATUS).startsWith("showcase.clouds.changing|"))
        frames(320)
        assertEquals("showcase.clouds.status|75|1.5", game.text(ShowcaseClouds.STATUS))

        click(game, FeatureShowcase.focusButtonName("lights"))
        assertFalse(panel.visible, "another area hides the panel")
    }

    @Test
    fun GameUiPanel_OpensWithItsArea_AndHidesWithCloseOrAnotherArea() = play { game ->
        val panel = game.named(ShowcaseGameUi.CANVAS).requireComponent<UICanvasComponent>()
        frames(2)
        assertFalse(panel.visible, "no station's widgets cover the others")
        click(game, FeatureShowcase.focusButtonName(ShowcaseGameUi.AREA))
        assertTrue(panel.visible)
        click(game, ShowcaseGameUi.CLOSE)
        assertFalse(panel.visible)
        click(game, FeatureShowcase.focusButtonName(ShowcaseGameUi.AREA))
        click(game, FeatureShowcase.focusButtonName("lights"))
        assertFalse(panel.visible)
    }

    @Test
    fun SkillTree_ClosesWithTheKeyThatOpenedIt() = play { game ->
        val tree = game.named(ShowcaseSkills.TREE_SCREEN).requireComponent<UICanvasComponent>()
        frames(2)
        repeat(2) {
            tap(game, '='.code)
            assertTrue(tree.shown)
            tap(game, '='.code)
            assertFalse(tree.shown)
            frames(KEY_FRAMES)
            assertFalse(tree.shown, "the press that closed it does not open it again")
        }
    }

    @Test
    fun ReplayButtons_ThrowTheBall_AndOpenTheReplayScreen() = play { game ->
        frames(2)
        game.named(ShowcaseReplay.CANVAS).requireComponent<UICanvasComponent>().visible = true
        frames(2)
        val box = game.named("${ShowcaseReplay.BOX}6").requireComponent<Transform>()
        val top = box.translation.y
        click(game, ShowcaseReplay.THROW)
        frames(90)
        assertTrue(box.translation.y < top - 0.5f, "the top box fell: $top to ${box.translation.y}")
        click(game, ShowcaseReplay.SAVE)
        assertEquals("showcase.replay.unsupported|unsupported", game.text(ShowcaseReplay.STATUS))
        click(game, ShowcaseReplay.OPEN)
        assertNotNull(game.scene.replay, "the Replay screen shows the recording")
    }

    @Test
    fun SettingsScreen_ChangesVolumeFrameRateAndDisplay_RebindsAKey_AndEscapeOnlyClosesIt() = play { game ->
        frames(2)
        tap(game, 'M'.code)
        assertTrue(game.settingsShown, "M opens the screen")
        assertEquals("showcase.settings.volume|100", game.text(ShowcaseSettings.VOLUME))

        tap(game, Keys.LEFT, Keys.LEFT)
        assertEquals("showcase.settings.volume|90", game.text(ShowcaseSettings.VOLUME))
        tap(game, Keys.DOWN, Keys.DOWN, Keys.DOWN, Keys.RIGHT, Keys.ENTER)
        assertEquals("frameRate.30", game.text(ShowcaseSettings.FRAME_RATE))
        tap(game, Keys.DOWN, Keys.ENTER)
        assertEquals("display.fullscreen", game.text(ShowcaseSettings.DISPLAY))

        tap(game, Keys.DOWN, Keys.LEFT, Keys.LEFT, Keys.ENTER)
        assertEquals("showcase.settings.listening", game.text(ShowcaseSettings.STATUS))
        tap(game, Keys.ESCAPE)
        assertEquals("showcase.settings.cancelled", game.text(ShowcaseSettings.STATUS))
        assertTrue(game.settingsShown, "Escape only cancels the wait")

        tap(game, Keys.ENTER, 'O'.code)
        assertEquals("showcase.settings.swapped|O|Online: start race", game.text(ShowcaseSettings.STATUS))
        assertEquals("showcase.settings.ping|O / Y", game.text(ShowcaseSettings.PING))
        assertEquals("showcase.settings.presses|0", game.text(ShowcaseSettings.PRESSES))
        tap(game, 'O'.code)
        assertEquals("showcase.settings.presses|1", game.text(ShowcaseSettings.PRESSES))
        assertEquals(LOBBY, game.phase, "O no longer starts the race")

        tap(game, Keys.RIGHT, Keys.RIGHT, Keys.ENTER)
        assertEquals("showcase.settings.ping|P / Y", game.text(ShowcaseSettings.PING))
        tap(game, Keys.ESCAPE)
        assertTrue(!game.settingsShown, "Escape closes the screen")
        assertTrue(!game.pauseMenuShown, "that Escape does not open the pause menu")

        tap(game, Keys.ESCAPE)
        assertTrue(game.pauseMenuShown, "the next one does")
        tap(game, Keys.ESCAPE)
    }

    @Test
    fun SettingsScreen_MusicAndEffects_ChangeOnlyTheirOwnBus_AndTheNextPlayKeepsThem() {
        fun Game.levels() = listOf(ShowcaseSettings.MUSIC, ShowcaseSettings.EFFECTS).map(::text)
        fun levels(music: Int, effects: Int) =
            listOf("showcase.settings.music|$music", "showcase.settings.effects|$effects")
        play { game ->
            frames(2)
            tap(game, 'M'.code)
            val master = game.text(ShowcaseSettings.VOLUME)
            tap(game, Keys.DOWN, Keys.LEFT, Keys.LEFT, Keys.DOWN, Keys.LEFT)
            assertEquals(levels(90, 95), game.levels())
            assertEquals(master, game.text(ShowcaseSettings.VOLUME))
            tap(game, Keys.ESCAPE)
        }
        play { game ->
            frames(2)
            tap(game, 'M'.code)
            assertEquals(levels(90, 95), game.levels())
            tap(game, Keys.DOWN, Keys.RIGHT, Keys.RIGHT, Keys.DOWN, Keys.RIGHT)
            assertEquals(levels(100, 100), game.levels())
            tap(game, Keys.ESCAPE)
        }
    }

    @Test
    fun SettingsScreen_VolumeSlider_FollowsAMouseDrag_AndKeepsTheSelectionWhileHeld() = play { game ->
        frames(2)
        tap(game, 'M'.code)
        game.point(ShowcaseSettings.VOLUME_SLIDER, across = 0.75f)
        frames(2)
        game.hold(true)
        frames(3)
        assertEquals("showcase.settings.volume|75", game.text(ShowcaseSettings.VOLUME))
        game.point(ShowcaseSettings.FRAME_RATE_DOWN)
        frames(3)
        assertEquals("showcase.settings.volume|25", game.text(ShowcaseSettings.VOLUME))
        assertEquals(emptyList<String>(), game.lit, "the button under a drag stays out of it")
        game.hold(false)
        frames(3)
        assertEquals("showcase.settings.volume|25", game.text(ShowcaseSettings.VOLUME))
        assertEquals("frameRate.project", game.text(ShowcaseSettings.FRAME_RATE), "letting go presses nothing")
        game.point(ShowcaseSettings.VOLUME_SLIDER, across = 0.99f)
        game.hold(true)
        frames(3)
        game.hold(false)
        frames(3)
        assertEquals("showcase.settings.volume|100", game.text(ShowcaseSettings.VOLUME))
        tap(game, Keys.ESCAPE)
    }

    @Test
    fun SettingsScreen_AddsAndRemovesAKeyOfPing_KeptForTheNextPlay_UntilReset() {
        val remove = ShowcaseSettings.PING_REMOVE
        play { game ->
            frames(2)
            tap(game, 'M'.code)
            click(game, ShowcaseSettings.PING_ADD)
            tap(game, 'O'.code)
            assertEquals("showcase.settings.shared|O|Online: start race", game.text(ShowcaseSettings.STATUS))
            tap(game, Keys.ENTER, 'P'.code)
            assertEquals("showcase.settings.already|P", game.text(ShowcaseSettings.STATUS))
            tap(game, Keys.ENTER, 'Q'.code)
            assertEquals("showcase.settings.added|Q", game.text(ShowcaseSettings.STATUS))
            assertEquals("showcase.settings.ping|P / Y / O / Q", game.text(ShowcaseSettings.PING))
            tap(game, 'Q'.code)
            assertEquals("showcase.settings.presses|1", game.text(ShowcaseSettings.PRESSES))
            tap(game, Keys.ENTER)
            assertEquals("showcase.settings.full", game.text(ShowcaseSettings.STATUS))

            game.point("${remove}1")
            frames(2)
            assertEquals(listOf("${remove}1"), game.lit)
            click(game, "${remove}1")
            assertEquals("showcase.settings.removed|P", game.text(ShowcaseSettings.STATUS))
            assertEquals("showcase.settings.ping|Y / O / Q", game.text(ShowcaseSettings.PING))
            assertEquals(listOf("${remove}2"), game.lit, "the selection leaves the button that went")
            click(game, "${remove}3")
            assertEquals("showcase.settings.ping|Y / Q", game.text(ShowcaseSettings.PING))
            tap(game, 'P'.code)
            assertEquals("showcase.settings.presses|1", game.text(ShowcaseSettings.PRESSES), "P no longer pings")

            val input = session.playEngine().engine.systemManager.getSystem<InputSystem>()
            val bindings = requireNotNull(input).playerBindings
            bindings.stop()
            frames(2)
            assertEquals("showcase.settings.ping|P / Y", game.text(ShowcaseSettings.PING))
            bindings.start()
            frames(2)
            assertEquals("showcase.settings.ping|Y / Q", game.text(ShowcaseSettings.PING))
            game.focus("${remove}3")
            frames(2)
            tap(game, Keys.ENTER, Keys.ENTER)
            assertEquals("showcase.settings.ping|@showcase.settings.none", game.text(ShowcaseSettings.PING))
            assertEquals(listOf(ShowcaseSettings.PING_ADD), game.lit)
            tap(game, Keys.RIGHT, Keys.ENTER)
            assertEquals("showcase.settings.ping|P / Y", game.text(ShowcaseSettings.PING))
            tap(game, Keys.DOWN)
            assertEquals(listOf("${remove}4"), game.lit, "Down from Reset reaches the keys")
            tap(game, Keys.ESCAPE)
        }
    }

    @Test
    fun MouseAndKeyboardMixed_LightOneButton_InTheScriptedScreenAndThePauseMenu() = play { game ->
        frames(2)
        game.point(ShowcaseSettings.OPEN_BUTTON)
        frames(2)
        assertEquals(listOf(ShowcaseSettings.OPEN_BUTTON), game.lit)
        tap(game, 'M'.code)
        assertEquals(listOf(ShowcaseSettings.VOLUME_SLIDER), game.lit, "the button behind the screen went out")

        game.point(ShowcaseSettings.PING_RESET)
        frames(3)
        assertEquals(listOf(ShowcaseSettings.PING_RESET), game.lit)
        assertEquals("showcase.settings.reset.help", game.text(ShowcaseSettings.STATUS))
        tap(game, Keys.LEFT)
        assertEquals(listOf(ShowcaseSettings.PING_ADD), game.lit, "the mouse at rest lights nothing")
        game.point(ShowcaseSettings.CLOSE)
        frames(3)
        assertEquals(listOf(ShowcaseSettings.CLOSE), game.lit)
        assertEquals("showcase.settings.hint", game.text(ShowcaseSettings.STATUS))
        tap(game, Keys.ENTER)
        assertTrue(!game.settingsShown, "Enter presses the button the mouse chose")

        tap(game, Keys.ESCAPE)
        assertTrue(game.pauseMenuShown)
        val row = PauseMenu.OPTION_PREFIX + FrameRateOption.OPTION_ID
        game.point(row)
        frames(2)
        assertEquals(listOf(row), game.lit)
        tap(game, Keys.UP)
        assertEquals(1, game.lit.size, "${game.lit}")
        assertNotEquals(listOf(row), game.lit)
        tap(game, Keys.ESCAPE)
    }

    @Test
    fun TypingInTheNameField_PressesNoGameKey_AndTheKeysWorkAgainAfterTheFocusLeaves() = play { game ->
        game.openPanel()
        frames(2)
        game.focus(FeatureShowcase.ONLINE_NAME)
        frames(2)
        val start = Vector3f(game.camera.translation)

        type(game, "OWASD")
        assertEquals("OWASD", game.name)
        assertEquals(LOBBY, game.phase, "O starts no race")
        assertEquals(start, game.camera.translation, "W A S D leave the camera alone")

        game.press('W')
        frames(KEY_FRAMES)
        game.focus(FeatureShowcase.ONLINE_HOST)
        frames(KEY_FRAMES)
        assertEquals(start, game.camera.translation, "a key still held from typing does not act")
        game.release('W')
        frames(1)

        type(game, "W")
        assertNotEquals(start, game.camera.translation, "W flies again")
        type(game, "O")
        assertEquals(COUNTDOWN, game.phase, "O starts the race again")
        assertEquals("OWASDW", game.name, "nothing more reached the field")
    }

    @Test
    fun AchievementsPanel_ShowsTheGoalTheProjectDeclares() {
        val file = File(dir, "ShowcaseTyping/Assets/Data/${AchievementSet.FILE_NAME}")
        val declared = file.readText()
        val set = AchievementSet.decode(declared)
        file.writeText(set.copy(achievements = set.achievements.map { it.copy(goal = it.goal + 4) }).encode())
        try {
            play { game ->
                frames(2)
                val rows = FeatureShowcase.ACHIEVEMENTS_ROWS.map { row ->
                    game.named(row).requireComponent<UITextComponent>().args.last()
                }
                assertEquals(listOf("7", "5"), rows)
            }
        } finally {
            file.writeText(declared)
        }
    }

    @Test
    fun InstructionsAndAStationsPanel_ShowOneAtATime_TheLastAskedFor() = play { game ->
        val help = game.named(Instructions.PANEL).requireComponent<UIElementComponent>()
        val journal = game.named(FeatureShowcase.QUESTS_CANVAS).requireComponent<UICanvasComponent>()
        val tracker = game.named(FeatureShowcase.QUESTS_TRACKER_CANVAS).requireComponent<UICanvasComponent>()
        frames(2)
        assertTrue(help.visible, "the instructions show when Play starts")

        journal.visible = true
        tracker.visible = true
        frames(2)
        assertFalse(help.visible, "a station's panel hides them")
        assertTrue(journal.visible)

        tap(game, KEY_PAGE_DOWN)
        assertTrue(help.visible, "the player asked for them")
        assertFalse(journal.visible || tracker.visible, "the station's panel and tracker close")
    }

    @Test
    fun StationSigns_NameTheKeysThePlayerHasBound() = play { game ->
        fun keys(area: String) = game.named(ShowcaseBoards.textName(area)).requireComponent<WorldTextComponent>().args
        frames(2)
        assertEquals(listOf("Semicolon", "Apostrophe"), keys("achievements"))
        assertEquals(listOf("F6", "F7", "F8"), keys("quests"))
        assertEquals(listOf("C"), keys("ratios"))

        val input = requireNotNull(session.playEngine().engine.systemManager.getSystem<InputSystem>())
        input.actionMap.rebind(FeatureShowcase.QUESTS_START_ACTION, 0, ActionBinding.Key(KEY_HOME))
        frames(40)
        assertEquals(listOf("Home", "F7", "F8"), keys("quests"))
        input.actionMap.reset(FeatureShowcase.QUESTS_START_ACTION)
    }
}
