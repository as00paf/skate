package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.save.GameSaves
import com.pafoid.skate.engine.assets.save.SaveGame
import com.pafoid.skate.engine.assets.save.SaveGameStore
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.DestructionMode
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScatterItem
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.Fractured
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.physics3d.destruction.FractureData
import com.pafoid.skate.engine.physics3d.destruction.FracturePiece
import com.pafoid.skate.engine.terrain.scatter.ScatterItemKey
import com.pafoid.skate.engine.terrain.scatter.ScatterRecordKind
import com.pafoid.skate.engine.terrain.scatter.ScatterStateStore
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** PHY-55 (PHY-29 §9): broken props stay broken through saves, loads, late joins and scatter streaming. */
class DestructionSaveTest {
    private val worlds = ArrayList<IPhysics3D>()
    private val fractured = mutableListOf<Fractured>()
    private val warnings = mutableListOf<String>()
    private val dt = 1f / 60f

    @TempDir
    lateinit var dir: File

    @AfterEach
    fun tearDown() = worlds.forEach { it.destroy() }

    /** Two pieces side by side along X, the left one anchored. */
    private val fracture = FractureData(
        model = "",
        pieces = listOf(-0.25f, 0.25f).mapIndexed { i, x ->
            val hull = listOf(-0.2f, 0.2f).flatMap { dx -> listOf(-0.2f, 0.2f).flatMap { dy -> listOf(-0.2f, 0.2f).map { dz -> Vector3f(x + dx, dy, dz) } } }
            FracturePiece("shard$i", i, hull, Vector3f(x, 0f, 0f), volume = 0.064f, anchored = i == 0)
        },
    )

    /** A running world: its scene, systems and the props built by [props] (same names and GUIDs every time). */
    private inner class World(props: World.() -> Unit = { standardProps() }) {
        val events = EventSystem()
        val scene = Scene().apply { guid = "scene-guid" }
        val manager = SystemManager()
        val debris = DebrisSystem()
        lateinit var destruction: DestructionSystem

        fun prop(name: String, mode: DestructionMode, parent: GameObject = scene, integrity: Float = 100f, broken: Boolean = false) =
            GameObject(name).apply {
                guid = "guid-$name"
                addComponent(Transform(Vector3f(0f, 1f, 0f)))
                addComponent(RigidBody3D(0f, BodyType.Static))
                addComponent(BoxCollider3D(Vector3f(0.5f, 0.25f, 0.25f)))
                addComponent(RenderComponent(model = `3dModel`("crate.glb", listOf(MeshPart(name = "shard0"), MeshPart(name = "shard1")))))
                addComponent(
                    DestructibleComponent(
                        mode = mode, integrity = integrity, fracture = "crate.skfracture", brokenPrefab = "broken.prefab", broken = broken,
                    ),
                )
            }.also { parent.addChild(it) }

        fun standardProps() {
            prop("Shatter", DestructionMode.SHATTER)
            prop("Swap", DestructionMode.SWAP)
            prop("Remove", DestructionMode.REMOVE)
            prop("Damaged", DestructionMode.REMOVE)
            prop("Intact", DestructionMode.REMOVE)
        }

        init {
            props()
            val world = PhysicsBackends.create(PhysicsBackend.BULLET).also { worlds += it }
            val physics = PhysicsSystem(mockk(relaxed = true), events, world)
            destruction = DestructionSystem(
                events,
                prefabs = { ref -> if (ref == "broken.prefab") GameObject("Broken crate").apply { addComponent(Transform()) } else null },
                warn = { warnings += it }, queries = { physics.queries }, debris = debris,
                fractures = { if (it == "crate.skfracture") fracture else null },
            )
            scene.addComponent(ScenePhysicsComponent().apply { gravity.set(0f, 0f, 0f) })
            events.subscribe<Fractured> { fractured += it }
            manager.addSystem(physics)
            manager.addSystem(destruction)
            manager.addSystem(debris)
            manager.loadScene(scene)
            manager.start()
            scene.start()
            step(2)
        }

        fun step(n: Int = 1) = repeat(n) { manager.update(dt) }

        fun named(name: String) = scene.children.filter { it.name == name }
    }

    private fun GameObject.destructible() = getComponent<DestructibleComponent>()!!

    @Test
    fun SaveAndLoad_KeepsBrokenPropsBroken() {
        val saves = GameSaves(SaveGameStore(dir))
        val before = World()
        saves.register(before.destruction)
        listOf("Shatter", "Swap", "Remove").forEach { before.destruction.breakNow(before.named(it).single(), Vector3f(0f, 1f, 0f)) }
        before.destruction.damage(before.named("Damaged").single(), 40f, Vector3f())
        before.step(3)
        saves.save("slot", before.scene)
        saves.unregister(before.destruction)

        // A new session: the same scene file, unbroken, then the save
        fractured.clear()
        val after = World()
        saves.register(after.destruction)
        assertTrue(saves.load("slot", after.scene))
        after.step(2)

        assertEquals(1, after.named("Shatter").size, "the marker stays")
        val marker = after.named("Shatter").single()
        assertFalse(marker.isVisible)
        assertNull(marker.getComponent<RigidBody3D>())
        assertTrue(marker.destructible().broken)
        assertEquals(1, after.named("Shatter (remains)").size, "only the remains come back")
        assertEquals(0, after.debris.activeCount, "debris is never saved or replayed")
        assertTrue(after.named("Swap").isEmpty())
        assertEquals(1, after.named("Broken crate").size)
        assertTrue(after.named("Remove").isEmpty())
        assertEquals(60f, after.named("Damaged").single().destructible().integrity, 1e-4f)
        assertEquals(100f, after.named("Intact").single().destructible().integrity)
        assertTrue(fractured.isEmpty(), "a load replays no break")
        assertTrue(warnings.isEmpty(), "$warnings")
    }

    @Test
    fun Save_ListsBrokenAndDamagedPropsOnly() {
        val world = World()
        world.destruction.breakNow(world.named("Remove").single(), Vector3f())
        world.destruction.damage(world.named("Damaged").single(), 10f, Vector3f())
        world.step(2)

        val save = SaveGame().also(world.destruction::write)
        val text = save[destructionSaveSection("scene-guid")]!!.decodeToString()
        assertTrue("guid-Remove" in text && "guid-Damaged" in text, text)
        assertFalse("guid-Intact" in text || "guid-Shatter" in text, text)
    }

    @Test
    fun LoadedScene_ShowsPropsSavedBrokenWithoutEffects() {
        // A scene file whose props were saved broken (§9)
        val world = World {
            prop("Shatter", DestructionMode.SHATTER, broken = true)
            prop("Swap", DestructionMode.SWAP, broken = true)
            prop("Remove", DestructionMode.REMOVE, broken = true)
        }

        assertFalse(world.named("Shatter").single().isVisible)
        assertEquals(1, world.named("Shatter (remains)").size)
        assertEquals(1, world.named("Broken crate").size)
        assertTrue(world.named("Swap").isEmpty() && world.named("Remove").isEmpty())
        assertTrue(fractured.isEmpty())
        assertEquals(0, world.debris.activeCount)
    }

    @Test
    fun ShowBroken_RemainsWithoutDebrisOrEvents() {
        val world = World()
        val shatter = world.named("Shatter").single()

        assertTrue(world.destruction.showBroken(shatter))
        assertTrue(world.destruction.showBroken(world.named("Swap").single()))
        world.step(2)

        assertTrue(shatter.destructible().broken)
        assertEquals(1, world.named("Shatter (remains)").size)
        assertEquals(1, world.named("Broken crate").size)
        assertEquals(0, world.debris.activeCount)
        assertTrue(fractured.isEmpty())
        assertFalse(world.destruction.showBroken(shatter), "already broken")
    }

    @Test
    fun BreakNow_ReportsTheGivenImpulse() {
        val world = World()

        world.destruction.breakNow(world.named("Remove").single(), Vector3f(), impulse = 12.5f)
        world.step()

        assertEquals(12.5f, fractured.single().impulse)
        assertEquals(0L, fractured.single().seed, "only runtime cuts have a seed")
    }

    @Test
    fun MarkerLeavingTheScene_TakesItsRemains() {
        val world = World()
        val shatter = world.named("Shatter").single()
        world.destruction.breakNow(shatter, Vector3f(0f, 1f, 0f))
        world.step(2)
        assertEquals(1, world.named("Shatter (remains)").size)

        world.scene.removeChild(shatter)
        world.step()

        assertTrue(world.named("Shatter (remains)").isEmpty())
    }

    @Test
    fun ScatterSwap_KeepsAMarkerSoItsChunkRecordsItChanged() {
        val store = ScatterStateStore()
        val key = ScatterItemKey("rocks", 0, 0, 3)
        val terrain = GameObject("Terrain").apply { addComponent(Transform()) }
        val world = World {
            scene.addChild(terrain)
            val swap = prop("Swap", DestructionMode.SWAP, parent = terrain)
            ScatterItem.of(swap).bind(key, "rock.prefab", 0f, 0f, null, store) { 0f }
        }
        val swap = terrain.children.single { it.name == "Swap" }

        world.destruction.breakNow(swap, Vector3f())
        world.step()

        assertFalse(swap.isDead, "kept as a marker")
        assertFalse(swap.isVisible)
        val broken = terrain.children.single { it.name == "Broken crate" }
        assertTrue(broken.isRuntimeOnly)
        assertNull(store.record(key), "not DESTROYED: its chunk captures it CHANGED (broken) when it streams out")

        // Streamed out: the swapped-in prefab goes with it
        swap.getComponent<ScatterItem>()!!.released = true
        terrain.removeChild(swap)
        world.step()
        assertTrue(broken.isDead && broken.parent == null)
    }

    @Test
    fun ScatterRemove_RecordsDestroyed() {
        val store = ScatterStateStore()
        val key = ScatterItemKey("rocks", 0, 0, 4)
        val terrain = GameObject("Terrain").apply { addComponent(Transform()) }
        val world = World {
            scene.addChild(terrain)
            ScatterItem.of(prop("Remove", DestructionMode.REMOVE, parent = terrain)).bind(key, "rock.prefab", 0f, 0f, null, store) { 0f }
        }

        world.destruction.breakNow(terrain.children.single(), Vector3f())
        world.step()

        assertEquals(ScatterRecordKind.DESTROYED, store.record(key)?.kind)
    }

    @Test
    fun ScatterItemRespawnedBroken_IsShownBroken() {
        // Its chunk streamed back in with the recorded override `broken = true`
        val terrain = GameObject("Terrain").apply { addComponent(Transform()) }
        val world = World { scene.addChild(terrain) }
        world.prop("Shatter", DestructionMode.SHATTER, parent = terrain, broken = true)
        world.step()

        assertFalse(terrain.children.single { it.name == "Shatter" }.isVisible)
        assertEquals(1, terrain.children.count { it.name == "Shatter (remains)" })
        assertTrue(fractured.isEmpty())
    }
}
