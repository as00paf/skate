package com.pafoid.skate.engine.gameplay.skate.customize

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.defaults.EngineRoot
import com.pafoid.skate.engine.assets.strings.StringTables
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.skate.items.SkateItems
import com.pafoid.skate.engine.gameplay.skate.prefabs.SkateboardShape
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

class SkateCustomizationTest {

    private val dir: File = createTempDirectory("gpl112").toFile()
    private val logger = LoggerService().apply { consoleSink = { _, _ -> } }
    private val store = GameSettingsStore(gameSettingsFileIn(dir), logger)

    @AfterEach
    fun cleanup() {
        SkateCustomization.reset()
        dir.deleteRecursively()
    }

    private fun option(id: String) = SkateCustomization.options().single { it.id == id }

    private fun level(player: Boolean = true) = Scene("MainScene").apply {
        isRunning = true
        addChild(UiFactory.create(UiKind.PAUSE_MENU))
        val skater = GameObject("Skater").addComponent(Transform()).addComponent(SkateStateComponent())
        if (player) skater.addComponent(PlayerController())
        addChild(skater)
    }

    private fun button(menu: PauseMenuSystem, name: String): UIButtonComponent {
        val root = requireNotNull(menu.menu) { "menu closed" }
        val row = requireNotNull(PauseMenu.find(root, name)) { "no row $name" }
        return requireNotNull(row.getComponent<UIButtonComponent>()) { "$name is not a button" }
    }

    @Test
    fun theDefaults_KeepTheScenesLook() {
        option("customize.deck").apply("blue")
        SkateCustomization.options().forEach { it.apply(it.default) }
        assertEquals(SkateLook.DEFAULT, SkateCustomization.current)
    }

    @Test
    fun eachOption_SetsItsSlot_AndUnknownIdsGiveTheDefault() {
        option("customize.head").apply("none")
        option("customize.torso").apply(SkateItems.JACKET)
        option("customize.trucks").apply("gold")
        option("customize.wheels").apply("blue")

        val look = SkateCustomization.current
        assertEquals(Outfit.Bare, look.outfit[SkateCustomization.HEAD_SLOT])
        assertEquals(Outfit.Item(SkateItems.JACKET), look.outfit[SkateCustomization.TORSO_SLOT])
        assertFalse(SkateCustomization.EYES_SLOT in look.outfit)
        assertEquals(Vector3f(0.75f, 0.5f, 0.12f), look.board[SkateboardShape.Part.TRUCKS])
        assertEquals(Vector3f(0.05f, 0.2f, 0.75f), look.board[SkateboardShape.Part.WHEELS])

        option("customize.head").apply("gone")
        option("customize.trucks").apply("gone")
        assertFalse(SkateCustomization.HEAD_SLOT in SkateCustomization.current.outfit)
        assertFalse(SkateboardShape.Part.TRUCKS in SkateCustomization.current.board)
    }

    @Test
    fun theFirstBoardChoice_IsTheBoardsOwnColour() {
        SkateCustomization.BOARD_SLOTS.forEach { assertEquals(null, it.colors.first().value, it.optionId) }
    }

    @Test
    fun theOptions_ShowOnlyOverAPlayerSkater_AsOneCustomizeGroup() {
        val opts = SkateCustomization.options()
        assertEquals(SkateCustomization.OPTION_IDS, opts.map { it.id })
        assertTrue(opts.all { it.shownIn(level()) && it.group == SkateCustomization.GROUP })
        assertFalse(opts.any { it.shownIn(level(player = false)) })
    }

    @Test
    fun pauseMenu_CustomizePageCyclesASlot_SavesIt_AndTheNextRunLoadsIt() {
        val options = GameOptions().apply { SkateCustomization.options().forEach(::register) }
        val menu = PauseMenuSystem(setFrozen = {}, options = options, settings = { store }).also { it.init(level()) }
        requireNotNull(button(menu, PauseMenu.GROUP_PREFIX + SkateCustomization.GROUP).onClick) { "no onClick" }()
        val deck = button(menu, PauseMenu.OPTION_PREFIX + "customize.deck")
        requireNotNull(deck.onClick) { "no onClick" }()

        assertEquals("customize.deck.blue", deck.labelKey)
        assertEquals(Vector3f(0.02f, 0.1f, 0.55f), SkateCustomization.current.board[SkateboardShape.Part.ART])
        assertEquals("blue", GameSettingsStore(store.file, logger).settings.options["customize.deck"], "saved to disk")

        SkateCustomization.reset()
        val again = GameOptions().apply { SkateCustomization.options().forEach(::register) }
        PauseMenuSystem(setFrozen = {}, options = again, settings = { store }).init(level())
        assertEquals(Vector3f(0.02f, 0.1f, 0.55f), SkateCustomization.current.board[SkateboardShape.Part.ART])
    }

    @Test
    fun everyLabel_IsInTheEngineTables_InEnglishAndFrench() {
        val tables = File(EngineRoot.dir, Assets.Strings.GAME_STRINGS)
        val keys = SkateCustomization.options().flatMap { o -> o.values.map(o.labelKey) } +
            "pause.group.${SkateCustomization.GROUP}"
        val english = StringTables.merged(tables).stringPropertyNames()
        val french = tables.listFiles { f -> f.name.endsWith("_fr.properties") }.orEmpty()
            .flatMapTo(HashSet()) { StringTables.read(it).stringPropertyNames() }

        assertEquals(emptyList<String>(), keys.filterNot { it in english }, "missing in English")
        assertEquals(emptyList<String>(), keys.filterNot { it in french }, "missing in French")
    }

    @Test
    fun boardParts_HoldTheWholeBoard_AndReadBackAsArrays() {
        val whole = SkateboardShape.mesh()
        val parts = SkateboardShape.parts()
        assertEquals(SkateboardShape.Part.entries.toSet(), parts.keys)
        assertEquals(whole.triangleCount, parts.values.sumOf { it.triangleCount })

        parts.values.forEach { mesh ->
            val arrays = MeshArrays.of(mesh)
            assertEquals(mesh.vertexCount * 3, arrays.positions.size)
            assertEquals(mesh.vertexCount * 3, arrays.normals.size)
            assertEquals(mesh.vertexCount * 2, arrays.uvs.size)
            assertEquals(mesh.triangleCount * 3, arrays.indices.size)
            assertTrue(arrays.indices.all { it in 0 until mesh.vertexCount })
        }
    }

    @Test
    fun boardMaterials_MatchTheBoardsOwnColours() {
        SkateboardShape.Part.entries.forEach { part ->
            val material = BoardLookMaterials.of(part)
            assertEquals("skateboard.${part.name.lowercase()}", material.name)
            assertTrue(material.baseColor.x in 0f..1f && material.baseColor.w == 1f)
        }
        assertEquals(1f, BoardLookMaterials.of(SkateboardShape.Part.WHEELS, Vector3f(1f)).baseColor.x, 1e-6f)
    }
}
