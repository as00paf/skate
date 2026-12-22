package com.pafoid.skate.engine.gameplay.skate.customize

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.events.ItemEquipped
import com.pafoid.skate.engine.events.ItemUnequipped
import com.pafoid.skate.engine.gameplay.items.ItemStack
import com.pafoid.skate.engine.gameplay.skate.prefabs.SkateboardShape
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f
import java.util.WeakHashMap

/**
 * Applies [SkateCustomization.current] to the player's skaters while the game runs (also behind the paused menu):
 * the outfit through their [EquipmentComponent] and the equip events, the board colours through a runtime-only
 * [LOOK_CHILD] that draws the board in parts in place of its model. In edit mode the scene keeps its own look.
 *
 * A slot is set again only when the player's pick for it changes, so items equipped from the inventory stay on.
 */
class SkateCustomizationSystem(
    private val events: EventSystem,
    private val meshes: BoardLookMeshes = BoardLookMeshes.POOL,
    private val look: () -> SkateLook = { SkateCustomization.current },
) : System() {

    override val runsWhilePaused: Boolean get() = true

    private class Dressed {
        val authored = HashMap<String, ItemStack?>()
        val applied = HashMap<String, Outfit?>()
    }

    private class Recoloured(val visual: RenderComponent, val child: GameObject)

    private val skaters = query(PlayerController::class, SkateStateComponent::class)
    private val dressed = WeakHashMap<GameObject, Dressed>()
    private val boards = WeakHashMap<GameObject, Recoloured>()
    private var partsModel: `3dModel`? = null

    override fun init(scene: Scene) {
        super.init(scene)
        dressed.clear()
        boards.clear()
    }

    override fun update(dt: Float) {
        if (!scene.isRunning) return restoreAll()
        val wanted = look()
        val ridden = HashSet<GameObject>()
        skaters.forEach { skater ->
            dress(skater, wanted.outfit)
            scene.boardOf(skater)?.let { board ->
                ridden += board
                recolour(board, wanted.board)
            }
        }
        boards.keys.filter { it !in ridden }.forEach(::restoreBoard)
    }

    override fun destroy() {
        restoreAll()
        partsModel?.mesh?.forEach(meshes::release)
        partsModel = null
        super.destroy()
    }

    private fun dress(skater: GameObject, outfit: Map<String, Outfit>) {
        val equipment = skater.getComponent<EquipmentComponent>() ?: return
        val state = dressed.getOrPut(skater) { Dressed() }
        SkateCustomization.OUTFIT_SLOTS.forEach { slot ->
            val pick = outfit[slot.slot]
            if (state.applied[slot.slot] == pick) return@forEach
            if (slot.slot !in state.authored) state.authored[slot.slot] = equipment.equipped[slot.slot]?.copy()
            val target = when (pick) {
                null -> state.authored[slot.slot]?.copy()
                Outfit.Bare -> null
                is Outfit.Item -> ItemStack(pick.itemId, 1)
            }
            wear(skater, equipment, slot.slot, target)
            state.applied[slot.slot] = pick
        }
    }

    private fun wear(owner: GameObject, equipment: EquipmentComponent, slot: String, target: ItemStack?) {
        val worn = equipment.equipped[slot]
        if (worn?.itemId == target?.itemId) return
        if (worn != null) {
            equipment.equipped.remove(slot)
            events.publish(ItemUnequipped(owner, slot, worn))
        }
        if (target != null) {
            equipment.equipped[slot] = target
            events.publish(ItemEquipped(owner, slot, target))
        }
    }

    private fun recolour(board: GameObject, colors: Map<SkateboardShape.Part, Vector3f>) {
        if (colors.isEmpty()) return restoreBoard(board)
        val rc = (boards[board] ?: start(board))?.child?.getComponent<RenderComponent>() ?: return
        SkateboardShape.Part.entries.forEach { part ->
            val name = BoardLookMaterials.nameOf(part)
            val color = colors[part] ?: part.color
            val current = rc.materialOverrides[name]?.baseColor
            val material = BoardLookMaterials.of(part, color)
            if (current != material.baseColor) rc.materialOverrides[name] = material
        }
    }

    private fun start(board: GameObject): Recoloured? {
        val visual = visualOf(board) ?: return null
        val rc = requireNotNull(visual.getComponent<RenderComponent>()) { "${visual.name} has no RenderComponent" }
        val child = GameObject(LOOK_CHILD).apply { isRuntimeOnly = true }
            .addComponent(Transform())
            .addComponent(RenderComponent(parts(), castShadow = rc.castShadow, receiveShadow = rc.receiveShadow))
        visual.addChild(child)
        rc.enabled = false
        return Recoloured(rc, child).also { boards[board] = it }
    }

    private fun parts(): `3dModel` = partsModel ?: `3dModel`(
        path = "",
        mesh = SkateboardShape.parts().map { (part, mesh) ->
            val name = BoardLookMaterials.nameOf(part)
            meshes.upload(MeshArrays.of(mesh), BoardLookMaterials.of(part)).also { it.name = name }
        },
    ).also { partsModel = it }

    private fun restoreBoard(board: GameObject) {
        val state = boards.remove(board) ?: return
        state.visual.enabled = true
        state.child.parent?.removeChild(state.child)
        state.child.destroy()
    }

    private fun restoreAll() {
        boards.keys.toList().forEach(::restoreBoard)
        dressed.forEach { (skater, state) ->
            val equipment = skater.getComponent<EquipmentComponent>() ?: return@forEach
            state.authored.forEach { (slot, stack) -> wear(skater, equipment, slot, stack?.copy()) }
        }
        dressed.clear()
    }

    companion object {
        /** The runtime-only child that draws a recoloured board; never saved. */
        const val LOOK_CHILD = "Board Look"
    }
}

internal fun Scene.boardOf(skater: GameObject): GameObject? =
    skater.getComponent<MountRiderComponent>()?.mountTargetName?.takeIf { it.isNotBlank() }?.let { findFirstByName(it) }

/** What draws [board] now: the player's recoloured parts, else its own model. */
internal fun drawnBoard(board: GameObject): RenderComponent? {
    val visual = visualOf(board) ?: return null
    val look = visual.children.firstOrNull { it.name == SkateCustomizationSystem.LOOK_CHILD }
    return (look ?: visual).getComponent<RenderComponent>()
}

private fun visualOf(board: GameObject): GameObject? =
    sequenceOf(board).plus(board.children.filter { it.name != SkateCustomizationSystem.LOOK_CHILD })
        .firstOrNull { it.getComponent<RenderComponent>()?.model != null }
