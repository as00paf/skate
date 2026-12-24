package com.pafoid.skate.templates

import com.pafoid.skate.editor.vcs.VcsAuthor
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.gameplay.camera.FirstPersonLook
import com.pafoid.skate.engine.gameplay.camera.FollowCameraSettings
import com.pafoid.skate.engine.gameplay.skate.customize.SkateCustomization
import com.pafoid.skate.engine.gameplay.skate.input.SkateControls
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.InputSchemeTracker
import com.pafoid.skate.engine.ui.FrameLimiter
import com.pafoid.skate.engine.ui.FrameRateOption
import com.pafoid.skate.engine.ui.GameOptions
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.ui.PauseMenu
import com.pafoid.skate.engine.ui.PauseMenuSystem
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UiFactory
import com.pafoid.skate.engine.ui.UiKind
import com.pafoid.skate.engine.ui.definition
import com.pafoid.skate.engine.ui.gameSettingsFileIn
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Each template's new project opens a pause menu with only the rows that template needs. */
class TemplatePauseMenuTest {

    private val dir: File = Files.createTempDirectory("skate-pause-menu").toFile()
    private val creator = ProjectCreator(Serializer(), author = { VcsAuthor("Test", "test@example.com") })

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    /** The options every host registers, in the hosts' order: the engine's frame rate, then the skate options. */
    private fun hostOptions() = GameOptions().apply {
        register(FrameRateOption.option(FrameLimiter(), projectFps = 0))
        register(SkateControls.option())
        register(SkateControls.deviceOption(InputSchemeTracker()))
        FollowCameraSettings.options().forEach(::register)
        FirstPersonLook.options().forEach(::register)
        SkateCustomization.options().forEach(::register)
    }

    /**
     * A level with a skater, so the skate options' scene check passes and only the template's hidden rows decide what
     * the menu shows.
     */
    private fun levelWithASkater() = Scene("Level").apply {
        isRunning = true
        addChild(UiFactory.create(UiKind.PAUSE_MENU))
        addChild(GameObject("Skater").addComponent(SkateStateComponent()).addComponent(PlayerController()))
        addChild(GameObject("Camera").addComponent(FollowCameraComponent()))
    }

    /** The rows of the pause menu a new [templateId] project shows, read back from its `game.settings.json`. */
    private fun menuOf(templateId: String): PauseMenuSystem {
        val projectDir = creator.prepare("P_${templateId.replace('-', '_')}", dir, NewProjectSettings(templateId, copyEngineDefaults = false)).getOrThrow()
        val store = GameSettingsStore(gameSettingsFileIn(projectDir), LoggerService())
        return PauseMenuSystem(setFrozen = {}, options = hostOptions(), settings = { store })
            .also { it.init(levelWithASkater()) }
    }

    private fun rows(menu: PauseMenuSystem) = PauseMenu.definition(menu.menu!!).map { it.name }

    private val head = listOf("Title", PauseMenu.RESUME)
    private val tail = listOf(PauseMenu.QUIT, PauseMenu.VOLUME_LABEL, PauseMenu.VOLUME)
    private val frameRate = PauseMenu.OPTION_PREFIX + FrameRateOption.OPTION_ID
    private val skateOptions = listOf(SkateControls.OPTION_ID, SkateControls.DEVICE_OPTION_ID)
        .map { PauseMenu.OPTION_PREFIX + it } +
        listOf(FollowCameraSettings.GROUP, SkateCustomization.GROUP).map { PauseMenu.GROUP_PREFIX + it }

    private val expected: Map<String, List<String>> = mapOf(
        EmptyTemplate.ID to head + listOf(PauseMenu.RESTART, PauseMenu.SAVE_ROW, PauseMenu.LANGUAGE, frameRate) + tail,
        SkateGameTemplate.ID to head + listOf(PauseMenu.RESTART, PauseMenu.SAVE_ROW, PauseMenu.LANGUAGE, frameRate) + skateOptions + tail,
        FeatureShowcaseTemplate.ID to head + listOf(PauseMenu.RESTART, PauseMenu.SAVE_ROW, PauseMenu.LANGUAGE, frameRate) + skateOptions + tail,
        TetrisTemplate.ID to head + listOf(PauseMenu.RESTART, PauseMenu.LANGUAGE) + tail,
        MarbleRunTemplate.ID to head + listOf(PauseMenu.RESTART, PauseMenu.LANGUAGE, frameRate) + tail,
        BigIslandTemplate.ID to head + listOf(PauseMenu.RESTART, PauseMenu.LANGUAGE, frameRate, PauseMenu.QUIT),
        ParkourTemplate.ID to head + listOf(PauseMenu.RESTART, PauseMenu.LANGUAGE, frameRate) + tail,
        RacingTemplate.ID to head + listOf(PauseMenu.RESTART, PauseMenu.LANGUAGE, frameRate) + tail,
        FpsArenaTemplate.ID to head + listOf(PauseMenu.RESTART, PauseMenu.LANGUAGE, frameRate) + tail,
    )

    @Test
    fun TemplatePauseMenu_EveryTemplateHasASnapshot() {
        assertEquals(TemplateRegistry.ids().toSet(), expected.keys)
    }

    @Test
    fun TemplatePauseMenu_EachTemplateShowsOnlyItsRows() {
        TemplateRegistry.ids().forEach { id ->
            assertEquals(expected.getValue(id), rows(menuOf(id)), "pause menu of $id")
        }
    }

    @Test
    fun TemplatePauseMenu_PanelFitsTheShownRows() {
        TemplateRegistry.ids().forEach { id ->
            val menu = menuOf(id)
            val entries = PauseMenu.definition(menu.menu!!)
            val panel = PauseMenu.find(menu.menu!!, PauseMenu.PANEL)!!.getComponent<UIElementComponent>()!!.height
            // Padding 2 x 32 plus the built-in menu's 6 units of slack, then each row and the spacing between rows.
            val fit = 70f + entries.sumOf { it.height.toDouble() }.toFloat() + PauseMenu.SPACING * (entries.size - 1)
            assertEquals(fit, panel, 0.01f, "panel height of $id")
        }
    }

    @Test
    fun TemplatePauseMenu_KnownOptionsAreTheHostsOptions() {
        assertEquals(hostOptions().all.map { it.id }.toSet(), TemplatePauseMenu.KNOWN_OPTIONS)
    }
}
