package com.pafoid.skate.engine.gameplay.skate.customize

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.ItemEquipped
import com.pafoid.skate.engine.events.ItemUnequipped
import com.pafoid.skate.engine.gameplay.items.ItemStack
import com.pafoid.skate.engine.gameplay.skate.items.SkateItems
import com.pafoid.skate.engine.gameplay.skate.prefabs.SkateboardShape
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.removeComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SkateCustomizationSystemTest {

    private val events = EventSystem(LoggerService().apply { consoleSink = { _, _ -> } })
    private var look = SkateLook.DEFAULT
    private val equipped = mutableListOf<String>()
    private val unequipped = mutableListOf<String>()

    init {
        events.subscribe<ItemEquipped> { equipped += "${it.slotId}=${it.stack.itemId}" }
        events.subscribe<ItemUnequipped> { unequipped += "${it.slotId}=${it.stack.itemId}" }
    }

    private val system = SkateCustomizationSystem(events, BoardLookMeshes.CPU_ONLY) { look }

    private val ownModel = `3dModel`("engine:Models/skateboard.obj", listOf(MeshPart(name = "skateboard")))

    private fun level() = Scene("MainScene").apply {
        isRunning = true
        val wear = linkedMapOf(
            SkateCustomization.HEAD_SLOT to ItemStack(SkateItems.HAT, 1),
            SkateCustomization.EYES_SLOT to ItemStack(SkateItems.GLASSES, 1),
        )
        addChild(
            GameObject("Skater").addComponent(Transform()).addComponent(PlayerController())
                .addComponent(SkateStateComponent()).addComponent(EquipmentComponent(wear))
                .addComponent(MountRiderComponent(mountTargetName = "Skateboard")),
        )
        val board = GameObject("Skateboard").addComponent(Transform())
        board.addChild(GameObject("Skateboard Model").addComponent(Transform()).addComponent(RenderComponent(ownModel)))
        addChild(board)
    }

    private fun Scene.worn(): Map<String, String> {
        val skater = requireNotNull(findFirstByName("Skater")) { "no Skater" }
        val equipment = requireNotNull(skater.getComponent<EquipmentComponent>()) { "no equipment" }
        return equipment.equipped.mapValues { it.value.itemId }
    }

    private fun Scene.visual(): GameObject = requireNotNull(findFirstByName("Skateboard Model")) { "no board model" }

    private fun Scene.ownRender(): RenderComponent =
        requireNotNull(visual().getComponent<RenderComponent>()) { "no rc" }

    private fun Scene.lookChild(): GameObject? =
        visual().children.firstOrNull { it.name == SkateCustomizationSystem.LOOK_CHILD }

    private fun run(scene: Scene) {
        system.init(scene)
        system.update(1f / 60f)
    }

    @Test
    fun theDefaultLook_LeavesTheSceneAlone() {
        val scene = level()
        run(scene)
        assertEquals(mapOf("HEAD" to SkateItems.HAT, "EYES" to SkateItems.GLASSES), scene.worn())
        assertNull(scene.lookChild())
        assertTrue(scene.ownRender().enabled)
        assertTrue(equipped.isEmpty() && unequipped.isEmpty())
    }

    @Test
    fun outfitPicks_TakeOffAndPutOnItems_AndPublishTheEquipEvents() {
        val scene = level()
        look = SkateLook(outfit = mapOf("HEAD" to Outfit.Bare, "TORSO" to Outfit.Item(SkateItems.JACKET)))
        run(scene)

        assertEquals(mapOf("EYES" to SkateItems.GLASSES, "TORSO" to SkateItems.JACKET), scene.worn())
        assertEquals(listOf("HEAD=${SkateItems.HAT}"), unequipped)
        assertEquals(listOf("TORSO=${SkateItems.JACKET}"), equipped)
    }

    @Test
    fun backToTheDefault_PutsBackTheScenesItems() {
        val scene = level()
        look = SkateLook(outfit = mapOf("HEAD" to Outfit.Bare, "TORSO" to Outfit.Item(SkateItems.JACKET)))
        run(scene)
        look = SkateLook.DEFAULT
        system.update(1f / 60f)

        assertEquals(mapOf("EYES" to SkateItems.GLASSES, "HEAD" to SkateItems.HAT), scene.worn())
    }

    @Test
    fun anUnchangedPick_DoesNotUndoAnItemEquippedInGame() {
        val scene = level()
        look = SkateLook(outfit = mapOf("HEAD" to Outfit.Bare))
        run(scene)
        val skater = requireNotNull(scene.findFirstByName("Skater")) { "no Skater" }
        requireNotNull(skater.getComponent<EquipmentComponent>()) { "no equipment" }.equipped["HEAD"] =
            ItemStack(SkateItems.HAT, 1)
        system.update(1f / 60f)

        assertEquals(SkateItems.HAT, scene.worn()["HEAD"])
    }

    @Test
    fun boardColours_DrawTheBoardInColouredParts_InPlaceOfItsModel() {
        val scene = level()
        look = SkateLook(board = mapOf(SkateboardShape.Part.ART to Vector3f(0.02f, 0.1f, 0.55f)))
        run(scene)

        val child = requireNotNull(scene.lookChild()) { "no look child" }
        assertTrue(child.isRuntimeOnly, "never saved")
        assertFalse(scene.ownRender().enabled, "the board's own model is hidden")
        assertSame(ownModel, scene.ownRender().model)
        val rc = requireNotNull(child.getComponent<RenderComponent>()) { "no rc" }
        val model = requireNotNull(rc.model) { "no parts" }
        assertEquals(SkateboardShape.Part.entries.map(BoardLookMaterials::nameOf), model.mesh.map { it.name })
        assertEquals(
            BoardLookMaterials.of(SkateboardShape.Part.ART, Vector3f(0.02f, 0.1f, 0.55f)).baseColor,
            rc.materialOverrides.getValue("skateboard.art").baseColor,
        )
        assertEquals(
            BoardLookMaterials.of(SkateboardShape.Part.WHEELS).baseColor,
            rc.materialOverrides.getValue("skateboard.wheels").baseColor,
            "a part without a pick keeps its own colour",
        )
        assertTrue(scene.visual().persistentChildren.isEmpty())
    }

    @Test
    fun boardColoursBackToTheDefault_ShowTheBoardsOwnModelAgain() {
        val scene = level()
        look = SkateLook(board = mapOf(SkateboardShape.Part.WHEELS to Vector3f(1f)))
        run(scene)
        look = SkateLook.DEFAULT
        system.update(1f / 60f)

        assertNull(scene.lookChild())
        assertTrue(scene.ownRender().enabled)
    }

    @Test
    fun editMode_KeepsTheScenesLook_AndUndoesThePlayersOnStop() {
        val scene = level()
        look = SkateLook(
            outfit = mapOf("HEAD" to Outfit.Bare),
            board = mapOf(SkateboardShape.Part.TRUCKS to Vector3f(0.75f, 0.5f, 0.12f)),
        )
        run(scene)
        scene.isRunning = false
        system.update(1f / 60f)

        assertEquals(SkateItems.HAT, scene.worn()["HEAD"])
        assertNull(scene.lookChild())
        assertTrue(scene.ownRender().enabled)

        val edited = level().apply { isRunning = false }
        run(edited)
        assertEquals(SkateItems.HAT, edited.worn()["HEAD"])
        assertNull(edited.lookChild())
    }

    @Test
    fun aSkaterTheAiDrives_IsNotDressed() {
        val scene = level()
        val skater = requireNotNull(scene.findFirstByName("Skater")) { "no Skater" }
        skater.removeComponent<PlayerController>()
        look = SkateLook(outfit = mapOf("HEAD" to Outfit.Bare))
        run(scene)

        assertEquals(SkateItems.HAT, scene.worn()["HEAD"])
    }
}
