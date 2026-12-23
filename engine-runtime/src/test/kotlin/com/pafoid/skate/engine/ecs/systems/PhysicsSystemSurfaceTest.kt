package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.terrain.Biome
import com.pafoid.skate.engine.terrain.LayerRule
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.terrain.TerrainWeights
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

class PhysicsSystemSurfaceTest {

    /** A flat 16 m terrain at [at], every biome rule painting [layer], whose surface is set to [surface]. */
    private fun terrain(at: Vector3f, layer: Int, surface: String) = GameObject("Terrain").apply {
        val component = TerrainComponent(sizeMetres = 16f, sampleSpacing = 1f, chunkQuads = 8).apply {
            recipe = TerrainPreset.FLAT.recipe()
            biomes.clear()
            biomes += Biome("all", layerRules = listOf(LayerRule(layer = layer)))
            layers[layer] = layers[layer].copy(surface = surface)
            runtime.ensureBuilt(key(1L), parallel = false)
        }
        addComponent(Transform(Vector3f(at)).also { it.worldMatrix.translation(at) })
        addComponent(component)
    }

    private fun crate(at: Vector3f) = GameObject("Crate").apply {
        addComponent(Transform(Vector3f(at)))
        addComponent(RigidBody3D(10f))
        addComponent(BoxCollider3D(Vector3f(0.5f)))
    }

    private class World(val physics: PhysicsSystem, val manager: SystemManager, val scene: Scene)

    private fun world(vararg objects: GameObject, physics3d: IPhysics3D? = null): World {
        NativeLibraryLoader().loadNativeLibrary()
        val physics = PhysicsSystem(mockk<DebugRenderer>(relaxed = true), physics3d = physics3d)
        val manager = SystemManager().apply { addSystem(physics); start() }
        val scene = Scene().apply {
            addComponent(ScenePhysicsComponent())
            objects.forEach { addChild(it) }
        }
        manager.loadScene(scene)
        return World(physics, manager, scene)
    }

    @Test
    fun aBodyOverATerrainLayer_GetsThatLayersSurface_FromPhysicsSystemSurfaceQueries() {
        val ice = terrain(Vector3f(), layer = 1, surface = "ice")
        val snow = terrain(Vector3f(40f, 0f, 0f), layer = 3, surface = "snow")
        val onIce = crate(Vector3f(2f, 1f, -3f))
        val onSnow = crate(Vector3f(42f, 1f, 3f))
        val w = world(ice, snow, onIce, onSnow)

        w.scene.isRunning = true
        repeat(60) { w.manager.update(1f / 60f) }

        assertEquals(2, w.physics.surfaceQueries.terrainCount)
        val a = onIce.requireComponent<RigidBody3D>().getWorldPosition()
        val b = onSnow.requireComponent<RigidBody3D>().getWorldPosition()
        assertSame(SurfaceTypes.ICE, w.physics.surfaceQueries.surfaceAt(a.x, a.z), "crate at $a")
        assertSame(SurfaceTypes.SNOW, w.physics.surfaceQueries.surfaceAt(b.x, b.z), "crate at $b")
        assertSame(SurfaceTypes.DEFAULT, w.physics.surfaceQueries.surfaceAt(20f, 0f), "between the terrains")
    }

    @Test
    fun theRefresh_FollowsTheScene_TerrainsRemovedAndWaterAdded() {
        val ground = terrain(Vector3f(), layer = 1, surface = "ice")
        val pool = GameObject("Pool").apply {
            val at = Vector3f(4f, 0.5f, 4f)
            addComponent(Transform(Vector3f(at)).also { it.worldMatrix.translation(at) })
            addComponent(WaterComponent(sizeX = 4f, sizeZ = 4f, depth = 2f, waves = mutableListOf()))
        }
        val w = world(ground, pool)
        w.scene.isRunning = true
        w.manager.update(1f / 60f)

        assertSame(SurfaceTypes.WATER, w.physics.surfaceQueries.surfaceAt(4f, 4f), "water above the ground wins")
        assertSame(SurfaceTypes.ICE, w.physics.surfaceQueries.surfaceAt(-4f, -4f))

        ground.requireComponent<TerrainComponent>().enabled = false
        w.manager.update(1f / 60f)
        assertEquals(0, w.physics.surfaceQueries.terrainCount)
        assertSame(SurfaceTypes.DEFAULT, w.physics.surfaceQueries.surfaceAt(-4f, -4f))
    }

    /** Half rock, half ice through the splat: the crate on ice slides much farther, on every backend. */
    @ParameterizedTest
    @MethodSource("backends")
    fun contactFriction_FollowsTheSplat_AtARockIceBorder(backend: PhysicsBackend) {
        val ground = GameObject("Terrain").apply {
            val component = TerrainComponent(sizeMetres = 64f, sampleSpacing = 1f, chunkQuads = 16).apply {
                recipe = TerrainPreset.FLAT.recipe()
                biomes.clear()
                biomes += Biome("all", layerRules = listOf(LayerRule(layer = 0)))
                layers[0] = layers[0].copy(surface = "ice")
                layers[2] = layers[2].copy(surface = "rock")
                runtime.ensureBuilt(key(1L), parallel = false)
                for (cz in 0 until 4) for (cx in 0 until 2) {
                    val splat = runtime.chunk(cx, cz).orFail().splat.orFail()
                    for (o in splat.indices step TerrainWeights.LAYERS) {
                        for (l in 0 until TerrainWeights.LAYERS) splat[o + l] = 0
                        splat[o + 2] = 255.toByte()
                    }
                }
            }
            addComponent(Transform(Vector3f()).also { it.worldMatrix.identity() })
            addComponent(component)
        }
        val onRock = crate(Vector3f(-6f, 1f, -24f))
        val onIce = crate(Vector3f(6f, 1f, -24f))
        val w = world(ground, onRock, onIce, physics3d = PhysicsBackends.create(backend))
        w.scene.isRunning = true
        repeat(30) { w.manager.update(1f / 60f) }

        assertSame(SurfaceTypes.ROCK, w.physics.surfaceQueries.surfaceAt(-6f, -24f))
        assertSame(SurfaceTypes.ICE, w.physics.surfaceQueries.surfaceAt(6f, -24f))
        val bodies = listOf(onRock, onIce).map { it.requireComponent<RigidBody3D>() }
        val start = bodies.map { it.getWorldPosition().z }
        bodies.forEach { it.linearVelocity = Vector3f(0f, 0f, 5f) }
        repeat(180) { w.manager.update(1f / 60f) }
        val (rock, ice) = bodies.mapIndexed { i, b -> b.getWorldPosition().z - start[i] }
        assertTrue(ice > 2f * rock, "$backend: ice side $ice m vs rock side $rock m")
        assertTrue(rock > 0.1f, "$backend: the rock crate moved ($rock m)")
    }

    /** The default car, small-chassised on Simple (VehicleScenarioTest), [y] metres up at [x]. */
    private fun car(backend: PhysicsBackend, x: Float, y: Float) = GameObject("Car").apply {
        addComponent(Transform(Vector3f(x, y, 0f)))
        addComponent(RigidBody3D(1000f))
        val simple = backend == PhysicsBackend.SIMPLE
        addComponent(BoxCollider3D(if (simple) Vector3f(0.2f, 0.1f, 0.2f) else Vector3f(1f, 0.3f, 1.8f)))
        addComponent(VehicleComponent())
    }

    /** Wheels on terrain read its splat surface, wheels on a mesh body its material's (PhysicsSystem's lookup). */
    @ParameterizedTest
    @MethodSource("backends")
    fun wheelStates_ReadTheSurfaceUnderEachWheel_TerrainSplatAndMeshMaterial(backend: PhysicsBackend) {
        val ground = terrain(Vector3f(-16f, 0f, 0f), layer = 1, surface = "ice")
        val deck = GameObject("Deck").apply {
            addComponent(Transform(Vector3f(16f, -0.5f, 0f)))
            addComponent(RigidBody3D(0f, BodyType.Static))
            addComponent(BoxCollider3D(Vector3f(6f, 0.5f, 6f)))
            addComponent(RenderComponent(material = Material().apply { surface = "metal" }))
        }
        val onIce = car(backend, x = -16f, y = 2f)
        val onDeck = car(backend, x = 16f, y = 2f)
        val w = world(ground, deck, onIce, onDeck, physics3d = PhysicsBackends.create(backend))
        w.scene.isRunning = true
        repeat(90) { w.manager.update(1f / 60f) }

        for ((car, surface) in listOf(onIce to "ice", onDeck to "metal")) {
            val states = requireNotNull(car.getComponent<VehicleComponent>()) { "${car.name}: vehicle" }.wheelStates
            assertEquals(4, states.size, "$backend")
            states.forEachIndexed { i, s ->
                assertTrue(s.grounded, "$backend: ${car.name} wheel $i grounded at ${s.contactPoint}")
                assertEquals(surface, s.contactSurface, "$backend: wheel $i at ${s.contactPoint}")
            }
        }
    }

    companion object {
        @JvmStatic
        fun backends(): List<PhysicsBackend> = PhysicsBackends.core() + PhysicsBackend.SIMPLE
    }
}
