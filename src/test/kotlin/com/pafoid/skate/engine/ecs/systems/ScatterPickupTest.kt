package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.InteractableComponent
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.PickupComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.ScatterItem
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemDef
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.terrain.Biome
import com.pafoid.skate.engine.terrain.ScatterRule
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.terrain.scatter.ScatterItemKey
import com.pafoid.skate.engine.terrain.scatter.ScatterRecordKind
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * GPL-57 (ECS-37 review points 3 and 5): a scatter item the player picks up is detached and recorded `TAKEN`, and it
 * does not come back when its chunk reloads, even past its rule's respawn time; a destroyed one does.
 */
class ScatterPickupTest {
    private val events = EventSystem()
    private val items = ItemDatabase().apply { register(ItemDef("coin", maxStack = 99)) }
    private val scene = Scene("pickups").also { it.isRunning = true }
    private val terrain = TerrainComponent(sizeMetres = 64f, sampleSpacing = 1f, chunkQuads = 16).apply {
        applyPreset(TerrainPreset.FLAT)
        biomes.clear()
        biomes.add(Biome(name = "Yard", scatter = listOf(ScatterRule(
            id = "coins", prefab = "Prefabs/coin.prefab", densityPer100m2 = 5f, minSpacing = 4f, maxEntities = 10_000,
            avoidStamps = false, respawnAfterSeconds = RESPAWN,
        ))))
    }
    private val ground = GameObject("Ground").addComponent(Transform()).addComponent(terrain)
    private val streaming = TerrainScatterEntitySystem(ScatterPrefabResolver {
        GameObject("Coin").addComponent(Transform()).addComponent(InteractableComponent(radius = 1f))
            .addComponent(PickupComponent("coin", 1, autoPickup = true))
    })
    private val player = GameObject("Player").addComponent(Transform(Vector3f(0f, -50f, 0f)))
        .addComponent(PlayerController()).addComponent(InventoryComponent(4))
    private val inventory = InventorySystem(events, items)
    private val interaction = InteractionSystem(events)
    private val transforms = TransformSystem()

    init {
        scene.addChild(ground)
        scene.addChild(player)
        terrain.runtime.ensureBuilt(terrain.key(7L), parallel = false)
        listOf(streaming, inventory, interaction, transforms).forEach { it.init(scene) }
        settle()
    }

    private fun settle() = repeat(40) { streaming.update(0f) }
    private val store get() = terrain.runtime.scatterState
    private fun keyOf(go: GameObject): ScatterItemKey = go.getComponent<ScatterItem>()!!.key!!
    private fun inChunk(cx: Int, cz: Int) = streaming.spawned(terrain).filter { keyOf(it).let { k -> k.cx == cx && k.cz == cz } }

    private fun reload(cx: Int, cz: Int) {
        val chunk = terrain.runtime.removeChunk(cx, cz)!!
        settle()
        terrain.runtime.putChunk(chunk)
        settle()
    }

    /** Walks the player onto [coin] for one frame of play. */
    private fun walkOnto(coin: GameObject) {
        transforms.update(0f)
        player.getComponent<Transform>()!!.translation.set(coin.getComponent<Transform>()!!.worldMatrix.getTranslation(Vector3f()))
        transforms.update(0f)
        interaction.update(0f)
    }

    @Test
    fun APickedUpScatterItem_IsTaken_AndStaysGonePastItsRespawnTime() {
        val coin = inChunk(1, 1).first()
        val key = keyOf(coin)
        val count = inChunk(1, 1).size

        walkOnto(coin)
        assertEquals(1, player.getComponent<InventoryComponent>()!!.inventory.count("coin"), "in the inventory")
        assertEquals(ScatterRecordKind.TAKEN, store.record(key)?.kind, "taken, not destroyed")
        assertTrue(coin.isDead || coin.parent == null, "gone from the world")
        assertNull(coin.getComponent<ScatterItem>(), "detached from the terrain first")

        terrain.runtime.stateTime += RESPAWN * 3
        reload(1, 1)
        assertEquals(ScatterRecordKind.TAKEN, store.record(key)?.kind)
        assertTrue(inChunk(1, 1).none { keyOf(it) == key }, "the player has it: it never comes back")
        assertEquals(count - 1, inChunk(1, 1).size)
    }

    @Test
    fun ADestroyedScatterItem_ComesBackAfterItsRespawnTime() {
        val coin = inChunk(1, 1).first()
        val key = keyOf(coin)
        coin.destroy()
        streaming.update(0f)
        assertEquals(ScatterRecordKind.DESTROYED, store.record(key)?.kind)

        terrain.runtime.stateTime += RESPAWN * 3
        reload(1, 1)
        assertNull(store.record(key))
        assertTrue(inChunk(1, 1).any { keyOf(it) == key }, "destroyed items respawn, taken ones do not")
    }

    private companion object {
        const val RESPAWN = 60f
    }
}
