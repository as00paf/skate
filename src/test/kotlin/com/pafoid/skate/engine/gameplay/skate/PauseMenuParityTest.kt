package com.pafoid.skate.engine.gameplay.skate
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.systems.EditorPauseActions
import com.pafoid.skate.editor.systems.GameSettingsBinding
import com.pafoid.skate.editor.ui.actions.PlayControls
import com.pafoid.skate.editor.ui.actions.PlayRequest
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.pack.PackedStrings
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.gameplay.BuiltInFeatures
import com.pafoid.skate.engine.gameplay.skate.input.ControlSchemes
import com.pafoid.skate.engine.gameplay.skate.input.SkateControls
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.launcher.GameStartup
import com.pafoid.skate.engine.launcher.GameView
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.ui.FrameLimiter
import com.pafoid.skate.engine.ui.FrameRateOption
import com.pafoid.skate.engine.ui.GameSettings
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.ui.PauseMenu
import com.pafoid.skate.engine.ui.PauseMenuEntry
import com.pafoid.skate.engine.ui.PauseMenuEntry.Kind
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UiFactory
import com.pafoid.skate.engine.ui.UiInputFrame
import com.pafoid.skate.engine.ui.UiInputSystem
import com.pafoid.skate.engine.ui.UiKind
import com.pafoid.skate.engine.ui.UiLayoutSystem
import com.pafoid.skate.engine.ui.UiScreenSize
import com.pafoid.skate.engine.ui.definition
import com.pafoid.skate.engine.ui.gameSettingsFileIn
import com.pafoid.skate.engine.ui.snapshot
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Esc in the exported game shows the same menu as editor Play. Each host is set up as its entry point does it; every
 * row, value, text and style must match, only the host action differs.
 */
class PauseMenuParityTest {

    private val root: File = kotlin.io.path.createTempDirectory("parity").toFile()
    private var projects = 0

    /** [editorSettings] is what the editor saved in its game.settings.json. */
    private fun project(editorSettings: GameSettings? = null, configure: Project.() -> Unit = {}): Project {
        val folder = File(root, "P${projects++}").apply { mkdirs() }
        val project = Project(name = "P", projectPath = File(folder, "P.skateproject").path, defaultScene = "", scenesPath = emptyList())
        project.configure()
        editorSettings?.let { s -> GameSettingsStore(gameSettingsFileIn(folder), LoggerService()).update { s } }
        return project
    }

    /** [skater]: the scene has a skater, so the skate options are in the menu. */
    private class Host(screen: UiScreenSize, skater: Boolean = true, configure: Host.() -> Unit) {
        val engine = Engine().also { it.runtimePlaying = true }
        val hostActions = mutableListOf<String>()
        val pause = engine.createPauseMenu(defer = { it() })
        private var frame = UiInputFrame()
        val scene = Scene("Level").apply { addChild(UiFactory.create(UiKind.PAUSE_MENU)) }

        init {
            // As Engine.uiSystems: saved options apply when the settings store attaches.
            engine.gameLocale.onStoreChanged { pause.settingsChanged() }
            BuiltInFeatures.install(engine)
            configure()
            if (skater) scene.addChild(GameObject("Skater").addComponent(SkateStateComponent()))
            val input = UiInputSystem { frame }.also { it.onPause = pause::open }
            listOf(pause, UiLayoutSystem(screen = { screen }), input).forEach { engine.systemManager.addSystem(it) }
            engine.systemManager.start()
            engine.systemManager.loadScene(scene)
            scene.isRunning = true
            step()
        }

        fun step(f: UiInputFrame = UiInputFrame()) {
            frame = f
            engine.systemManager.update(1f / 60f)
        }

        fun esc() = step(UiInputFrame(cancel = true, pause = true))

        fun click(name: String) {
            val r = PauseMenu.find(pause.menu!!, name)!!.getComponent<UIElementComponent>()!!.rect
            val s = pause.menu!!.getComponent<UICanvasComponent>()!!.scale
            val x = (r.x + r.w / 2f) * s
            val y = (r.y + r.h / 2f) * s
            step(UiInputFrame(x, y))
            step(UiInputFrame(x, y, pointerDown = true, pointerPressed = true))
            step(UiInputFrame(x, y, pointerReleased = true))
        }

        /** Canvas units, so hosts with different pixel sizes compare equal. */
        fun layout() = PauseMenu.definition(pause.menu!!).map { e ->
            val r = PauseMenu.find(pause.menu!!, e.name)!!.getComponent<UIElementComponent>()!!.rect
            e.name to listOf(r.x, r.y, r.w, r.h)
        }

        fun snapshot() = PauseMenu.snapshot(pause.menu!!, engine.gameStrings)

        /** A host-only HUD would differ here. */
        fun sceneObjects() = scene.children.filter { it !== pause.menu!! }.map { it.name }

        fun state() = "open=${pause.isOpen} paused=${engine.paused} locale=${engine.gameStrings.locale}"

        fun destroy() = engine.destroy()
    }

    private fun editorPlay(project: Project = project(), screen: UiScreenSize = UiScreenSize(1920, 1080), skater: Boolean = true) = Host(screen, skater) {
        engine.gameStrings.addStrings(Assets.Strings.GAME_STRINGS)
        GameSettingsBinding.install(engine.eventSystem, engine.gameLocale, engine.logger)
        engine.eventSystem.publish(ProjectEvent.Opened(project))
        // The editor restarts with Reset then Play, and quits with Stop.
        EditorPauseActions.install(engine.pauseActions) {
            object : PlayControls by PlayControls.None {
                override fun request(request: PlayRequest) {
                    if (request == PlayRequest.Reset) hostActions += "restart"
                    if (request == PlayRequest.Stop) hostActions += "quit"
                }
            }
        }
    }

    /** As an export of [project] then GameMain. */
    private fun exportedGame(project: Project = project(), screen: UiScreenSize = UiScreenSize(1920, 1080), skater: Boolean = true) = Host(screen, skater) {
        val editor = GameSettingsStore(gameSettingsFileIn(project.getProjectDirectory()), engine.logger).settings
        val out = File(project.getProjectDirectory(), "builds").apply { mkdirs() }
        val settings = GameSettingsStore(gameSettingsFileIn(out), engine.logger)
        settings.update {
            it.copy(supportedLanguages = project.supportedLanguages)
                .withEditorChoices(editor, project.supportedLanguages, project.startupLanguage)
        }
        engine.gameStrings.addStrings(PackedStrings.source(packedTables()))
        GameStartup.applyLanguage(project, settings)
        GameStartup.installFrameRate(engine.gameOptions, FrameLimiter(), project, settings)
        engine.gameLocale.attach(settings)
        engine.pauseActions.restart = { hostActions += "restart" }
        engine.pauseActions.quit = { hostActions += "quit" }
    }

    private fun packedTables(): Map<String, ByteArray> =
        PackedStrings.inputs(File(Assets.Strings.GAME_STRINGS)).associate { it.relativePath to it.bytes }

    private val hosts = mutableListOf<Host>()
    private fun Host.tracked() = also { hosts += it }

    @AfterEach
    fun cleanup() {
        hosts.forEach { it.destroy() }
        SkateControls.select(ControlSchemes.DEFAULT.id)
        runCatching { root.deleteRecursively() }
    }

    @Test
    fun BothHosts_UseTheSameMenuDefinition() {
        val p = project()
        val editor = editorPlay(p).tracked()
        val game = exportedGame(p).tracked()

        val expected = listOf(
            PauseMenuEntry("Title", Kind.TEXT, "pause.title", 90f),
            PauseMenuEntry(PauseMenu.RESUME, Kind.BUTTON, "pause.resume", 80f),
            PauseMenuEntry(PauseMenu.RESTART, Kind.BUTTON, "pause.restart", 80f),
            PauseMenuEntry(PauseMenu.SAVE_ROW, Kind.OTHER, "", 80f),
            PauseMenuEntry(PauseMenu.LANGUAGE, Kind.BUTTON, "pause.language", 80f),
            // Every engine registers the Frame rate row, so editor Play shows it too.
            PauseMenuEntry(PauseMenu.OPTION_PREFIX + FrameRateOption.OPTION_ID, Kind.BUTTON, FrameRateOption.labelKey(FrameRateOption.PROJECT), 80f),
            PauseMenuEntry(PauseMenu.OPTION_PREFIX + SkateControls.OPTION_ID, Kind.BUTTON, "controls.flick_it", 80f),
            PauseMenuEntry(PauseMenu.OPTION_PREFIX + SkateControls.DEVICE_OPTION_ID, Kind.BUTTON, "input.auto.keyboard", 80f),
            PauseMenuEntry(PauseMenu.QUIT, Kind.BUTTON, "pause.quit", 80f),
            PauseMenuEntry("VolumeLabel", Kind.TEXT, "pause.volume", 48f),
            PauseMenuEntry(PauseMenu.VOLUME, Kind.SLIDER, "", 40f),
        )
        assertEquals(expected, PauseMenu.definition(editor.pause.menu!!))
        assertEquals(PauseMenu.definition(editor.pause.menu!!), PauseMenu.definition(game.pause.menu!!))
    }

    @Test
    fun WithoutASkater_NeitherHostShowsTheSkateOptions_ButTheSavedSchemeStillApplies() {
        val p = project(GameSettings(options = mapOf(SkateControls.OPTION_ID to "buttons")))
        for (host in listOf(editorPlay(p, skater = false).tracked(), exportedGame(p, skater = false).tracked())) {
            host.esc()
            val names = PauseMenu.definition(host.pause.menu!!).map { it.name }
            assertTrue(PauseMenu.OPTION_PREFIX + FrameRateOption.OPTION_ID in names, "engine options stay: $names")
            val skateRows = listOf(SkateControls.OPTION_ID, SkateControls.DEVICE_OPTION_ID)
                .map { PauseMenu.OPTION_PREFIX + it }
            assertFalse(skateRows.any { it in names }, "no skater, no control scheme or input device: $names")
            assertEquals("buttons", SkateControls.scheme.id, "a skater spawned later plays the saved scheme")
        }
    }

    @Test
    fun BothHosts_ShowTheSameMenu_RowForRow_IncludingStylesAndTexts() {
        val p = project()
        val editor = editorPlay(p).tracked()
        val game = exportedGame(p).tracked()
        editor.esc()
        game.esc()

        val snapshot = editor.snapshot()
        assertEquals(snapshot, game.snapshot())
        assertTrue(snapshot.any { "\"Resume\"" in it }, snapshot.joinToString("\n"))
    }

    @Test
    fun ExportedGame_StartsWithTheEditorsLanguageAndOptions() {
        val p = project(
            GameSettings(
                locale = "fr", localeChosen = true,
                options = mapOf(SkateControls.OPTION_ID to "buttons", FrameRateOption.OPTION_ID to "60"),
            )
        ) { supportedLanguages = listOf("en", "fr") }
        val editor = editorPlay(p).tracked()
        val game = exportedGame(p).tracked()
        editor.esc()
        game.esc()

        assertEquals("fr", game.engine.gameStrings.locale)
        val snapshot = editor.snapshot()
        assertTrue(snapshot.any { "label=controls.buttons" in it }, snapshot.joinToString("\n"))
        assertTrue(snapshot.any { "label=frameRate.60" in it }, snapshot.joinToString("\n"))
        assertEquals(snapshot, game.snapshot())
    }

    @Test
    fun ExportedGame_AddsNoHudOfItsOwn() {
        val p = project()
        val editor = editorPlay(p).tracked()
        val game = exportedGame(p).tracked()

        assertEquals(editor.sceneObjects(), game.sceneObjects())
    }

    @Test
    fun BothHosts_LayOutTheMenuTheSame_AtTheSizeTheyRender() {
        // A 2560x1440 fullscreen game renders at that size ...
        val gameSize = GameView.resize(2560 to 1440, 1920 to 1080)!!
        assertEquals(2560 to 1440, gameSize)
        // ... like an editor viewport of the same shape: the menu lands at the same place in canvas units.
        val p = project()
        val editor = editorPlay(p, UiScreenSize(1280, 720)).tracked()
        val game = exportedGame(p, UiScreenSize(gameSize.first, gameSize.second)).tracked()
        editor.esc()
        game.esc()

        assertEquals(editor.layout(), game.layout())
    }

    @Test
    fun GameView_KeepsTheFramebuffer_WhenUnchangedOrMinimised() {
        assertNull(GameView.resize(1920 to 1080, 1920 to 1080))
        assertNull(GameView.resize(0 to 0, 1920 to 1080))
        assertEquals(1280 to 1024, GameView.resize(1280 to 1024, 1920 to 1080))
    }

    @Test
    fun BothHosts_BehaveTheSame_ForEveryMenuAction() {
        val editor = editorPlay().tracked()
        val game = exportedGame().tracked()
        val frameRate = PauseMenu.OPTION_PREFIX + FrameRateOption.OPTION_ID
        val controls = PauseMenu.OPTION_PREFIX + SkateControls.OPTION_ID

        fun script(h: Host): List<String> = buildList {
            add(h.state())
            h.esc(); add(h.state())                               // open + freeze
            h.esc(); add(h.state())                               // Esc closes
            h.esc(); h.click(PauseMenu.RESUME); add(h.state())    // Resume closes
            h.esc(); h.click(PauseMenu.LANGUAGE); add(h.state())  // Language switches, menu stays open
            h.click(PauseMenu.LANGUAGE); add(h.state())
            h.click(frameRate); h.click(controls); add(h.state()) // option rows cycle, menu stays open
            addAll(h.snapshot())
            h.click(PauseMenu.RESTART); add(h.state())            // Restart closes and unfreezes
            h.esc(); h.click(PauseMenu.QUIT); add(h.state())
            add("host=${h.hostActions}")
        }

        val editorTrace = script(editor)
        assertEquals(editorTrace, script(game))
        assertEquals("host=[restart, quit]", editorTrace.last())
    }
}
