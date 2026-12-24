package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ComponentRegistry
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The pause menu, inventory and container screens exist only in scenes that hold them. */
class GameScreensTest {

    private val events = EventSystem()
    private val items = ItemDatabase()

    private fun count(node: GameObject): Int = node.children.sumOf { 1 + count(it) }

    private fun systems(defined: MutableList<String> = mutableListOf()) = Triple(
        PauseMenuSystem(setFrozen = {}),
        InventoryScreenSystem(events, items).also { it.defineAction = { defined += InventoryScreen.ACTION } },
        ContainerScreenSystem(events, items),
    )

    private fun play(scene: Scene, vararg run: System) = run.forEach {
        it.init(scene)
        repeat(3) { _ -> it.update(1f / 60f) }
    }

    @Test
    fun aSceneWithoutTheScreens_GetsNoEntitiesInPlay() {
        val scene = Scene("Racing").apply {
            isRunning = true
            addChild(GameObject("Player").addComponent(PlayerController()).addComponent(InventoryComponent()))
        }
        val defined = mutableListOf<String>()
        val (pause, inventory, container) = systems(defined)
        play(scene, pause, inventory, container)
        pause.open()
        inventory.open()

        assertEquals(1, count(scene), "the scene still holds only its player")
        assertFalse(pause.isOpen)
        assertFalse(inventory.isOpen)
        assertNull(container.screen)
        assertTrue(defined.isEmpty(), "no inventory action without an inventory screen")
    }

    @Test
    fun eachScreen_BindsTheTreeTheSceneHolds() {
        val scene = playingLevel(UiKind.PAUSE_MENU, UiKind.INVENTORY_SCREEN, UiKind.CONTAINER_SCREEN)
        val before = count(scene)
        val defined = mutableListOf<String>()
        val (pause, inventory, container) = systems(defined)
        play(scene, pause, inventory, container)

        assertSame(scene.children[0], pause.menu)
        assertSame(scene.children[1], inventory.screen)
        assertSame(scene.children[2], container.screen)
        assertEquals(listOf(InventoryScreen.ACTION), defined)
        pause.open()
        assertTrue(pause.isOpen)
        assertEquals(before, count(scene) - pauseOptionRows(pause), "nothing but the game's own rows")
    }

    private fun pauseOptionRows(pause: PauseMenuSystem) =
        PauseMenu.find(pause.menu.orFail(), PauseMenu.PANEL).orFail()
            .children.count { it.name.startsWith(PauseMenu.OPTION_PREFIX) }

    @Test
    fun aBareMarker_GetsTheStockTreeInPlay_AndLosesItOutOfPlay() {
        val marker = GameObject("Game").addComponent(PauseMenuComponent())
        val scene = Scene("Level").apply { isRunning = true; addChild(marker) }
        val pause = PauseMenuSystem(setFrozen = {})
        play(scene, pause)

        val menu = pause.menu.orFail()
        assertSame(marker, menu.parent)
        assertTrue(menu.isRuntimeOnly, "never saved with the scene")
        assertTrue(Serializer().encode(marker).let { !it.contains(PauseMenu.PANEL) })
        pause.open()
        assertTrue(pause.isOpen)

        scene.isRunning = false
        pause.update(1f / 60f)
        assertFalse(pause.isOpen)
        assertTrue(marker.children.isEmpty())
        assertNull(pause.menu)
    }

    @Test
    fun aRowTheGameDeleted_IsLeftOut_AndTheMenuStillWorks() {
        val scene = playingLevel()
        val authored = scene.children.single()
        val panel = PauseMenu.find(authored, PauseMenu.PANEL).orFail()
        panel.removeChild(PauseMenu.find(panel, PauseMenu.RESTART).orFail())
        panel.removeChild(PauseMenu.find(panel, PauseMenu.LANGUAGE).orFail())
        val mode = GameOption("demo.mode", listOf("a", "b"), "a", { "mode.$it" }, {})
        val pause = PauseMenuSystem(setFrozen = {}, options = GameOptions().also { it.register(mode) })
        play(scene, pause)
        pause.open()

        assertTrue(pause.isOpen)
        val rows = panel.children.map { it.name }
        assertFalse(PauseMenu.RESTART in rows)
        assertTrue(PauseMenu.OPTION_PREFIX + mode.id in rows, "options still show without a Language row")
    }

    @Test
    fun theFactoryScreens_CarryTheirMarker_StartHidden_AndSurviveTheSceneFile() {
        val serializer = Serializer()
        mapOf(
            UiKind.PAUSE_MENU to PauseMenuComponent::class,
            UiKind.INVENTORY_SCREEN to InventoryScreenComponent::class,
            UiKind.CONTAINER_SCREEN to ContainerScreenComponent::class,
        ).forEach { (kind, marker) ->
            val screen = serializer.decode<GameObject>(serializer.encode(UiFactory.create(kind)))
            assertTrue(screen.components.any { marker.isInstance(it) }, kind.name)
            assertFalse(screen.requireComponent<UICanvasComponent>().visible, kind.name)
            assertTrue(screen.children.isNotEmpty(), kind.name)
        }
    }

    @Test
    fun theMarkers_AreComponentTypes() {
        listOf(PauseMenuComponent::class, InventoryScreenComponent::class, ContainerScreenComponent::class).forEach {
            assertEquals(it, ComponentRegistry.entry(it)?.create?.invoke()?.let { c -> c::class })
        }
    }
}
