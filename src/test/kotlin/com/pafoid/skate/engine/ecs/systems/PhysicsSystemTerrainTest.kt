package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.CollisionMeshSource
import com.pafoid.skate.engine.physics3d.CollisionMeshes
import com.pafoid.skate.engine.physics3d.ScatterCollider3DTest
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.terrain.Biome
import com.pafoid.skate.engine.terrain.ScatterRule
import com.pafoid.skate.engine.terrain.TerrainPreset
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** PHY-26: PhysicsSystem keeps chunk colliders for scene terrains, in edit mode and in Play. */
class PhysicsSystemTerrainTest {

    @Test
    fun sceneTerrain_GetsChunkColliders_AndACrateLandsOnIt() {
        NativeLibraryLoader().loadNativeLibrary()
        val physics = PhysicsSystem(mockk<DebugRenderer>(relaxed = true))
        val manager = SystemManager().apply { addSystem(physics); start() }

        val terrain = TerrainComponent(sizeMetres = 64f, sampleSpacing = 2f, heightScaleMetres = 16f, chunkQuads = 16).apply {
            applyPreset(TerrainPreset.ROLLING_HILLS)
            runtime.ensureBuilt(key(projectSeed = 3L), parallel = false)
        }
        val ground = GameObject("Terrain").apply {
            addComponent(Transform(Vector3f(0f, -4f, 0f)).also { it.worldMatrix.translation(0f, -4f, 0f) })
            addComponent(terrain)
        }
        val field = terrain.runtime.heightField!!
        val crate = GameObject("Crate").apply {
            addComponent(Transform(Vector3f(10f, field.heightAt(10f, -10f), -10f)))
            addComponent(RigidBody3D(10f))
            addComponent(BoxCollider3D(Vector3f(0.5f)))
        }
        val scene = Scene().apply {
            addComponent(ScenePhysicsComponent())
            addChild(ground)
            addChild(crate)
        }
        manager.loadScene(scene)

        // Edit mode: built on the first frame
        manager.update(1f / 60f)
        physics.onFrame(1f / 60f, 0f)
        assertEquals(4, physics.terrainColliderBodyCount)

        scene.isRunning = true
        repeat(180) { manager.update(1f / 60f) }

        val at = crate.getComponent<RigidBody3D>()!!.getWorldPosition()
        val surface = -4f + field.heightAt(at.x, at.z)
        assertTrue(at.y > surface && at.y < surface + 1.2f, "crate at $at, terrain surface $surface")

        terrain.collider = false
        manager.update(1f / 60f)
        assertEquals(0, physics.terrainColliderBodyCount)
    }

    @Test
    fun sceneTerrain_GetsScatterColliders_FromTheCollisionMeshSource() {
        NativeLibraryLoader().loadNativeLibrary()
        CollisionMeshes.source = CollisionMeshSource { if (it == "rock.glb") ScatterCollider3DTest.ROCK else null }
        try {
            val physics = PhysicsSystem(mockk<DebugRenderer>(relaxed = true))
            val manager = SystemManager().apply { addSystem(physics); start() }
            val terrain = TerrainComponent(sizeMetres = 32f, sampleSpacing = 1f, chunkQuads = 16).apply {
                applyPreset(TerrainPreset.FLAT)
                biomes.clear()
                biomes += Biome(scatter = listOf(ScatterRule(id = "rocks", model = "rock.glb", collider = true, densityPer100m2 = 4f, minSpacing = 3f)))
                runtime.ensureBuilt(key(projectSeed = 5L), parallel = false)
            }
            val scene = Scene().apply {
                addComponent(ScenePhysicsComponent())
                addChild(GameObject("Terrain").apply { addComponent(Transform()); addComponent(terrain) })
            }
            manager.loadScene(scene)
            physics.onFrame(1f / 60f, 0f)

            val items = terrain.runtime.chunks.sumOf { it.scatter.size }
            assertTrue(items > 0)
            assertEquals(items, physics.scatterColliderBodyCount)
        } finally {
            CollisionMeshes.source = CollisionMeshSource.NONE
        }
    }

    /** REN-38 task 18: in edit mode static and kinematic colliders answer raycasts (vegetation placement), nothing steps. */
    @Test
    fun editMode_StaticAndKinematicCollidersAnswerRaycasts_WithoutStepping() {
        NativeLibraryLoader().loadNativeLibrary()
        CollisionMeshes.source = CollisionMeshSource { if (it == "rock.glb") ScatterCollider3DTest.ROCK else null }
        try {
            val physics = PhysicsSystem(mockk<DebugRenderer>(relaxed = true))
            val manager = SystemManager().apply { addSystem(physics); start() }
            val terrain = TerrainComponent(sizeMetres = 32f, sampleSpacing = 1f, chunkQuads = 16).apply {
                applyPreset(TerrainPreset.FLAT)
                biomes.clear()
                biomes += Biome(scatter = listOf(ScatterRule(id = "rocks", model = "rock.glb", collider = true, densityPer100m2 = 0f)))
                runtime.ensureBuilt(key(projectSeed = 5L), parallel = false)
            }
            // The terrain is lowered so its flat surface is at y = 0 (items sit at the surface, terrain-local)
            val surface = terrain.runtime.heightField!!.heightAt(-8f, -8f)
            terrain.runtime.chunk(0, 0)!!.scatter = listOf(
                com.pafoid.skate.engine.terrain.ScatterInstance(0, 1, -8f, surface, -8f, 0f, 1f, 0f, 1f, 0f, 0.5f),
            )
            fun body(name: String, at: Vector3f, type: BodyType) = GameObject(name).apply {
                addComponent(Transform(Vector3f(at)))
                addComponent(RigidBody3D(if (type == BodyType.Dynamic) 1f else 0f, type))
                addComponent(BoxCollider3D(Vector3f(0.5f)))
            }
            val wall = body("Wall", Vector3f(5f, 3f, 5f), BodyType.Static)
            val lift = body("Lift", Vector3f(-5f, 3f, 5f), BodyType.Kinematic)
            val crate = body("Crate", Vector3f(5f, 10f, -5f), BodyType.Dynamic)
            val scene = Scene().apply {
                addComponent(ScenePhysicsComponent())
                addChild(
                    GameObject("Terrain").apply {
                        addComponent(Transform(Vector3f(0f, -surface, 0f)).also { it.worldMatrix.translation(0f, -surface, 0f) })
                        addComponent(terrain)
                    },
                )
                addChild(wall)
                addChild(lift)
                addChild(crate)
            }
            manager.loadScene(scene)
            repeat(10) {
                manager.update(1f / 60f)
                physics.onFrame(1f / 60f, 0f)
            }

            fun down(x: Float, z: Float) = physics.queries.raycast(Vector3f(x, 50f, z), Vector3f(x, -50f, z))
            assertEquals(3.5f, down(5f, 5f)!!.point.y, 0.05f, "static body")
            assertEquals(wall, down(5f, 5f)!!.gameObject)
            assertEquals(lift, down(-5f, 5f)!!.gameObject, "kinematic body")
            assertEquals(1f, down(-8f, -8f)?.point?.y ?: -999f, 0.05f, "scatter collider (a 1 m rock on the ground)")
            val onGround = down(-12f, -4f)
            assertNotNull(onGround, "terrain")
            assertEquals(0f, onGround!!.point.y, 0.05f, "terrain")
            // Nothing steps in edit mode: the crate hangs where it was placed
            assertEquals(10f, crate.getComponent<RigidBody3D>()!!.getWorldPosition().y, 1e-4f)
            assertEquals(10.5f, down(5f, -5f)!!.point.y, 0.05f, "a dynamic body answers too, at its placed pose")
        } finally {
            CollisionMeshes.source = CollisionMeshSource.NONE
        }
    }
}
