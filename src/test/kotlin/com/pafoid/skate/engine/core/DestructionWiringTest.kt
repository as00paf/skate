package com.pafoid.skate.engine.core

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.systems.DebrisSystem
import com.pafoid.skate.engine.physics3d.destruction.DEBRIS_BUDGET_LOW
import com.pafoid.skate.engine.physics3d.destruction.FractureData
import com.pafoid.skate.engine.physics3d.destruction.FracturePiece
import org.junit.jupiter.api.AfterEach
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.DestructionMode
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.ecs.systems.DestructionSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.PrefabFileResolver
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.events.DestructibleDamaged
import com.pafoid.skate.engine.events.Fractured
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * ECS-40: the destruction system as [Engine] registers it ([EngineWiring.destruction]): contacts from the physics step
 * break props, explosions find props through the physics queries, and a SWAP prop's broken prefab loads from its file.
 */
class DestructionWiringTest {
    @TempDir
    lateinit var project: File

    private val events = EventSystem()
    private val scene = Scene()
    private val manager = SystemManager()
    private val warnings = mutableListOf<String>()
    private val damaged = mutableListOf<DestructibleDamaged>()
    private val fractured = mutableListOf<Fractured>()
    private val dt = 1f / 60f

    private fun box(name: String, at: Vector3f, half: Float, mass: Float) = GameObject(name).apply {
        addComponent(Transform(Vector3f(at)))
        addComponent(RigidBody3D(mass))
        addComponent(BoxCollider3D(Vector3f(half)))
    }.also { scene.addChild(it) }

    /** `Prefabs/crate_broken.prefab`: what a broken crate turns into. */
    private fun brokenPrefab(): String {
        val serializer = Serializer()
        val broken = GameObject("CrateBroken").addComponent(Transform())
        PrefabStore(serializer).save(PrefabService(serializer).createAsset("crate_broken", broken), File(project, "Prefabs/crate_broken.prefab"))
        return "Prefabs/crate_broken.prefab"
    }

    private val fractures = HashMap<String, FractureData>()
    private var debris: DebrisSystem? = null

    @AfterEach
    fun resetQuality() = DebrisSettings.applyQuality("HIGH")

    private fun play(): DestructionSystem {
        NativeLibraryLoader().loadNativeLibrary()
        scene.addComponent(ScenePhysicsComponent().apply { gravity.set(0f, -9.81f, 0f) })
        events.subscribe<DestructibleDamaged> { damaged += it }
        events.subscribe<Fractured> { fractured += it }
        val physics = PhysicsSystem(mockk(relaxed = true), events)
        val resolver = PrefabFileResolver(Serializer(), { File(project, it).path })
        val debris = EngineWiring.debris { null }.also { debris = it }
        val destruction = EngineWiring.destruction(
            events, physics, resolver::instantiate, { warnings += it }, debris = debris, fractures = { fractures[it] },
        )
        manager.addSystem(physics)
        manager.addSystem(destruction)
        manager.addSystem(debris)
        manager.loadScene(scene)
        manager.start()
        scene.start()
        return destruction
    }

    @Test
    fun PlayedScene_AnImpactBreaksACrate_AndAnExplosionDamagesAnother() {
        box("Floor", Vector3f(0f, -0.5f, 0f), 0.5f, 0f).getComponent<Transform>()!!.scale.set(40f, 1f, 40f)
        // 10 kg from 5 m: ≈ 97 N·s at impact, ≈ 77 damage over the 20 N·s threshold breaks 50 integrity
        val dropped = box("Dropped", Vector3f(0f, 5.5f, 0f), 0.5f, 10f)
        dropped.addComponent(DestructibleComponent(
            mode = DestructionMode.SWAP, integrity = 50f, impactThreshold = 20f, impactDamagePerNs = 1f, brokenPrefab = brokenPrefab(),
        ))
        val barrel = box("Barrel", Vector3f(10f, 0.5f, 0f), 0.5f, 10f)
        barrel.addComponent(DestructibleComponent(mode = DestructionMode.REMOVE, integrity = 100f))
        val destruction = play()

        repeat(120) { manager.update(dt) }

        assertEquals(listOf(dropped), fractured.map { it.target }, "the drop broke the crate")
        assertFalse(dropped in scene.children)
        assertNotNull(scene.children.singleOrNull { it.name == "CrateBroken" }, "swapped for its broken prefab")
        assertTrue(warnings.isEmpty(), "$warnings")

        // 1 m from the barrel's centre with a 4 m radius: 80 × (1 − 1/4) = 60 damage, the barrel holds at 40
        val hit = destruction.explode(Vector3f(9f, 0.5f, 0f), radius = 4f, damage = 80f, impulse = 0f)
        manager.update(dt)

        assertTrue(barrel in hit, "$hit")
        assertEquals(60f, damaged.last { it.target === barrel }.amount, 1f)
        assertEquals(40f, barrel.getComponent<DestructibleComponent>()!!.integrity, 1f)
        assertTrue(barrel in scene.children)
    }

    /** [count] cube pieces in a row along X, as a `.skfracture` would hold them. */
    private fun shards(count: Int) = FractureData(
        model = "",
        pieces = (0 until count).map { i ->
            val x = (i - (count - 1) / 2f) * 0.3f
            val hull = listOf(-0.1f, 0.1f).flatMap { dx -> listOf(-0.1f, 0.1f).flatMap { dy -> listOf(-0.1f, 0.1f).map { dz -> Vector3f(x + dx, dy, dz) } } }
            FracturePiece("shard$i", i, hull, Vector3f(x, 0f, 0f), volume = 0.008f)
        },
    )

    @Test
    fun PlayedScene_AShatterPropBreaksIntoDebris_WithinTheQualityBudget() {
        DebrisSettings.applyQuality("LOW")
        fractures["crate.skfracture"] = shards(6)
        box("Floor", Vector3f(0f, -0.5f, 0f), 0.5f, 0f).getComponent<Transform>()!!.scale.set(40f, 1f, 40f)
        val crate = box("Crate", Vector3f(0f, 5.5f, 0f), 0.5f, 10f)
        crate.addComponent(RenderComponent(model = `3dModel`("crate.glb", (0 until 6).map { MeshPart(name = "shard$it") })))
        crate.addComponent(DestructibleComponent(
            mode = DestructionMode.SHATTER, fracture = "crate.skfracture", integrity = 50f, impactThreshold = 20f, impactDamagePerNs = 1f,
        ))
        play()

        repeat(120) { manager.update(dt) }

        assertEquals(DestructionMode.SHATTER, fractured.single().mode, "the drop shattered the crate: $warnings")
        assertFalse(crate in scene.children)
        val system = debris!!
        assertEquals(DEBRIS_BUDGET_LOW, system.maxActiveDebris, "Low quality's budget")
        assertEquals(6, system.activeCount)
        assertEquals(6, scene.children.count { it.name.startsWith("Crate piece") })

        DebrisSettings.applyQuality("MEDIUM")
        assertEquals(DebrisSettings.budgetFor("MEDIUM"), system.maxActiveDebris, "follows a quality change at once")
    }
}
