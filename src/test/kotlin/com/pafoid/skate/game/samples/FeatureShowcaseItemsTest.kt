package com.pafoid.skate.game.samples

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.Collider3D
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.InteractableComponent
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.PickupComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.TakeControlComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.InteractionSystem
import com.pafoid.skate.engine.ecs.systems.InventorySystem
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.events.InteractionFocusChanged
import com.pafoid.skate.engine.gameplay.appearance.SkeletonConfigs
import com.pafoid.skate.engine.gameplay.interaction.Interaction
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.ContainerScreenSystem
import com.pafoid.skate.engine.ui.ContainerSide
import com.pafoid.skate.engine.ui.InventoryScreenSystem
import com.pafoid.skate.engine.ui.InventoryTarget
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.game.items.SkateItems
import com.pafoid.skate.game.ui.GameUi
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector2f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.max

/**
 * TLG-15 (docs/testing/TLG-15.md): the Items area's player picks the hat up with F and the glasses on contact, and the
 * equip screen (B) opens on it and puts its jacket on, with the engine's own item, interaction and screen systems.
 */
class FeatureShowcaseItemsTest {

    private val assetsManager = mockk<AssetsManager>(relaxed = true).also {
        every { it.loadModel(any()) } returns `3dModel`(mesh = listOf(), skeleton = Skeleton(Bone(0, "root"), 1))
        every { it.loadAnimationSync(any()) } returns Animation("walking", emptyList(), 1f, "walking.fbx")
        every { it.getTexture(any()) } returns Texture()
    }
    private val engine = mockk<Engine>(relaxed = true).also { every { it.assetsManager } returns assetsManager }
    private val prefabs = PrefabsGenerator(engine).apply { projectAssetsDir = "P\\Assets\\" }
    private val scene = FeatureShowcase.populate(Scene(FeatureShowcase.SCENE_NAME), prefabs)
    private val area = FeatureShowcase.AREAS.single { it.key == "items" }

    private fun obj(name: String) = scene.findFirstByName(name) ?: error("'$name' missing")
    private val player get() = obj(FeatureShowcase.ITEMS_PLAYER)
    private fun GameObject.pos() = getComponent<Transform>()!!.translation

    @Test
    fun `the player is a controllable engine character with an inventory holding the jacket, and nothing worn`() {
        val p = player
        assertNotNull(p.getComponent<PlayerController>())
        assertNotNull(p.getComponent<CharacterBody3D>())
        assertEquals(FeatureShowcase.ITEMS_PLAYER_CAMERA, p.getComponent<TakeControlComponent>()!!.cameraName)
        assertEquals(FeatureShowcase.ITEMS_PLAYER, obj(FeatureShowcase.ITEMS_PLAYER_CAMERA)
            .getComponent<com.pafoid.skate.engine.ecs.components.FollowCameraComponent>()!!.targetName)
        assertEquals(listOf(SkateItems.JACKET), p.getComponent<InventoryComponent>()!!.inventory.slots.filterNotNull().map { it.itemId })
        assertTrue(p.getComponent<EquipmentComponent>()!!.equipped.isEmpty())

        val hat = obj(FeatureShowcase.ITEMS_HAT_PICKUP)
        assertEquals(SkateItems.HAT, hat.getComponent<PickupComponent>()!!.itemId)
        assertEquals(false, hat.getComponent<PickupComponent>()!!.autoPickup)
        assertEquals(Interaction.PICKUP, hat.getComponent<InteractableComponent>()!!.actionId)
        assertEquals(FeatureShowcase.PICKUP_PROMPT, hat.getComponent<InteractableComponent>()!!.promptKey)
        val glasses = obj(FeatureShowcase.ITEMS_GLASSES_PICKUP)
        assertEquals(SkateItems.GLASSES, glasses.getComponent<PickupComponent>()!!.itemId)
        assertEquals(true, glasses.getComponent<PickupComponent>()!!.autoPickup)
        assertTrue(File("assets/Data/strings/game/hud.properties").readText().contains("${FeatureShowcase.PICKUP_PROMPT}="), "the prompt is a game string")
    }

    @Test
    fun `the lane from the player to the pickups is on the pad and clear of every collider`() {
        val from = Vector2f(player.pos().x, player.pos().z)
        val to = Vector2f(obj(FeatureShowcase.ITEMS_GLASSES_PICKUP).pos().x, obj(FeatureShowcase.ITEMS_GLASSES_PICKUP).pos().z)
        listOf(from, to).forEach {
            assertTrue(abs(it.x - area.center.x) <= area.size.x - FeatureShowcase.WALKER_RADIUS && abs(it.y - area.center.z) <= area.size.z, "on the Items pad: $it")
        }
        val reach = obj(FeatureShowcase.ITEMS_HAT_PICKUP).getComponent<InteractableComponent>()!!.radius
        assertTrue(from.distance(Vector2f(obj(FeatureShowcase.ITEMS_HAT_PICKUP).pos().x, obj(FeatureShowcase.ITEMS_HAT_PICKUP).pos().z)) > reach,
            "the hat is out of reach at the start")
        // The Floor is under every lane; everything else standing on it must clear the walk.
        scene.children.filter { go -> go !== player && go.name != "Floor" && go.components.any { it is Collider3D || it is CharacterBody3D } }.forEach { go ->
            val c = Vector2f(go.pos().x, go.pos().z)
            val s = go.getComponent<Transform>()!!.scale
            val clearance = segmentDistance(c, from, to) - max(s.x, s.z)
            assertTrue(clearance > FeatureShowcase.WALKER_RADIUS, "${go.name} blocks the lane: $clearance m")
        }
    }

    @Test
    fun `walking up the lane, F picks the hat up, the glasses are taken on contact, and the equip screen puts the jacket on`() {
        val events = EventSystem()
        val items = ItemDatabase().also { SkateItems.load(it, null) }
        val focus = ArrayList<InteractionFocusChanged>()
        events.subscribe<InteractionFocusChanged> { if (it.interactor === player) focus += it }
        var pressF = false
        val inventory = InventorySystem(events, items, slotsOf = SkeletonConfigs::slotsOf).also { it.init(scene) }
        val interaction = InteractionSystem(events, pressed = { pressF && it === player }).also { it.init(scene) }
        val transforms = TransformSystem().also { it.init(scene) }
        scene.isRunning = true
        // T: Take Control makes the player's input local (GPL-65: F and B act only on the controlled character).
        val input = player.getComponent<InputStateComponent>()!!
        assertEquals(InputSource.NONE, input.source, "waits for T")
        input.source = InputSource.LOCAL
        fun walkTo(z: Float) {
            player.getComponent<Transform>()!!.translation.z = z
            transforms.update(0f)
            interaction.update(1f / 60f)
        }
        fun carried() = player.getComponent<InventoryComponent>()!!.inventory.slots.filterNotNull().map { it.itemId }

        walkTo(player.pos().z)
        assertNull(focus.lastOrNull()?.target, "nothing in reach at the start")

        val hat = obj(FeatureShowcase.ITEMS_HAT_PICKUP)
        walkTo(hat.pos().z - 1f)
        assertSame(hat, focus.last().target, "the hat is offered")
        assertEquals(FeatureShowcase.PICKUP_PROMPT, focus.last().promptKey)
        assertEquals(listOf(SkateItems.JACKET), carried(), "not taken without F")
        pressF = true
        interaction.update(1f / 60f)
        pressF = false
        assertEquals(listOf(SkateItems.JACKET, SkateItems.HAT), carried())
        assertNull(scene.findFirstByName(FeatureShowcase.ITEMS_HAT_PICKUP), "the hat pickup is gone")

        val glasses = obj(FeatureShowcase.ITEMS_GLASSES_PICKUP)
        walkTo(glasses.pos().z - FeatureShowcase.ITEMS_AUTO_REACH - 0.3f)
        assertNotNull(scene.findFirstByName(FeatureShowcase.ITEMS_GLASSES_PICKUP), "not yet: out of contact")
        walkTo(glasses.pos().z - 0.3f)
        assertEquals(listOf(SkateItems.JACKET, SkateItems.HAT, SkateItems.GLASSES), carried(), "taken with no press")
        assertNull(scene.findFirstByName(FeatureShowcase.ITEMS_GLASSES_PICKUP))

        // B: the screen opens on the Items player (the character under control), not on the Surfaces skater.
        val screen = InventoryScreenSystem(events, items, slotsOf = { inventory.slotsOf(it) }).also { it.init(scene) }
        screen.open()
        assertSame(player, screen.owner)
        assertTrue(listOf("HEAD", "EYES", "TORSO").all { it in screen.equipSlots(player) }, "${screen.equipSlots(player)}")
        listOf(SkateItems.JACKET to "TORSO", SkateItems.HAT to "HEAD", SkateItems.GLASSES to "EYES").forEach { (id, slot) ->
            val at = player.getComponent<InventoryComponent>()!!.inventory.slots.indexOfFirst { it?.itemId == id }
            screen.click(InventoryTarget.Slot(at))
            screen.click(InventoryTarget.Equip(slot))
        }
        assertEquals(mapOf("TORSO" to SkateItems.JACKET, "HEAD" to SkateItems.HAT, "EYES" to SkateItems.GLASSES),
            player.getComponent<EquipmentComponent>()!!.equipped.mapValues { it.value.itemId })
        assertTrue(carried().isEmpty(), "all worn")
        screen.close()
    }

    @Test
    fun `the overlay has the HUD prompt text the skate HUD writes, empty until something is in reach`() {
        val prompt = scene.findFirstByName(GameUi.PROMPT_NAME)
        assertNotNull(prompt, "the overlay has ${GameUi.PROMPT_NAME}")
        assertEquals("", prompt!!.getComponent<UITextComponent>()!!.key)
    }

    /** What T does (Take Control, GPL-62): the player's input comes from the local devices, so F acts for it (GPL-65). */
    private fun takeControl() {
        player.getComponent<InputStateComponent>()!!.source = InputSource.LOCAL
    }

    /** Where the player stands to open the chest, Items-local: up its lane, then right past the Mannequin. */
    private val chestSpot = Vector3f(0.5f, 0f, 1.4f)

    @Test
    fun `the chest is an open interactable, and the walk to it from the lane is clear`() {
        val chest = obj(FeatureShowcase.ITEMS_CHEST)
        val open = chest.getComponent<InteractableComponent>()!!
        assertEquals(Interaction.OPEN, open.actionId)
        assertEquals(FeatureShowcase.OPEN_PROMPT, open.promptKey)
        assertEquals(2f, open.radius)
        assertTrue(File("assets/Data/strings/game/hud.properties").readText().contains("${FeatureShowcase.OPEN_PROMPT}="))
        val spot = Vector3f(area.center).add(chestSpot)
        assertTrue(Vector2f(spot.x, spot.z).distance(chest.pos().x, chest.pos().z) < open.radius, "the spot is in reach")
        val hat = obj(FeatureShowcase.ITEMS_HAT_PICKUP).pos()
        assertTrue(Vector2f(hat.x, hat.z).distance(chest.pos().x, chest.pos().z) > open.radius, "picking the hat up never offers the chest")
        val from = Vector2f(player.pos().x, spot.z)
        val to = Vector2f(spot.x, spot.z)
        scene.children.filter { go -> go !== player && go.name != "Floor" && go.components.any { it is Collider3D || it is CharacterBody3D } }.forEach { go ->
            val c = Vector2f(go.pos().x, go.pos().z)
            val s = go.getComponent<Transform>()!!.scale
            assertTrue(segmentDistance(c, from, to) - max(s.x, s.z) > FeatureShowcase.WALKER_RADIUS, "${go.name} blocks the way to the chest")
        }
    }

    @Test
    fun `at the chest F shows Open, opens the container screen, and a click takes the chest's glasses`() {
        val events = EventSystem()
        val items = ItemDatabase().also { SkateItems.load(it, null) }
        val focus = ArrayList<InteractionFocusChanged>()
        events.subscribe<InteractionFocusChanged> { if (it.interactor === player) focus += it }
        var pressF = false
        InventorySystem(events, items, slotsOf = SkeletonConfigs::slotsOf).also { it.init(scene) }
        val interaction = InteractionSystem(events, pressed = { pressF && it === player }).also { it.init(scene) }
        val transforms = TransformSystem().also { it.init(scene) }
        val screen = ContainerScreenSystem(events, items).also { it.init(scene) }
        scene.isRunning = true
        takeControl()
        player.getComponent<Transform>()!!.translation.set(Vector3f(area.center).add(chestSpot))
        transforms.update(0f)
        interaction.update(1f / 60f)
        val chest = obj(FeatureShowcase.ITEMS_CHEST)
        assertSame(chest, focus.last().target, "the chest is offered")
        assertEquals(FeatureShowcase.OPEN_PROMPT, focus.last().promptKey)

        pressF = true
        interaction.update(1f / 60f)
        pressF = false
        repeat(2) { screen.update(1f / 60f) }
        assertTrue(screen.isOpen, "F opens the container screen")
        assertSame(player, screen.opener)
        assertSame(chest, screen.container)

        val stored = chest.getComponent<InventoryComponent>()!!.inventory
        val glasses = stored.slots.indexOfFirst { it?.itemId == SkateItems.GLASSES }
        screen.click(ContainerSide.STORED, glasses)
        val carried = player.getComponent<InventoryComponent>()!!.inventory.slots.filterNotNull().map { it.itemId }
        assertEquals(listOf(SkateItems.JACKET, SkateItems.GLASSES), carried)
        assertTrue(stored.slots.none { it?.itemId == SkateItems.GLASSES }, "taken out of the chest")

        // Walking away closes it.
        player.getComponent<Transform>()!!.translation.set(obj(FeatureShowcase.ITEMS_HAT_PICKUP).pos())
        transforms.update(0f)
        screen.update(1f / 60f)
        assertFalse(screen.isOpen, "out of reach, the screen closes")
    }

    private fun segmentDistance(p: Vector2f, a: Vector2f, b: Vector2f): Float {
        val ab = Vector2f(b).sub(a)
        val t = (Vector2f(p).sub(a).dot(ab) / ab.lengthSquared()).coerceIn(0f, 1f)
        return p.distance(Vector2f(a).fma(t, ab))
    }
}
