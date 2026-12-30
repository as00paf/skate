package com.pafoid.skate.engine.terrain.surface

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.AlphaMode
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.save.GameSaves
import com.pafoid.skate.engine.assets.save.SaveGame
import com.pafoid.skate.engine.assets.save.SaveGameStore
import com.pafoid.skate.engine.assets.save.SaveSections
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TrailWriterComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.TrailStampSystem
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.testing.orFail
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class MeshTrailsTest {
    @TempDir
    lateinit var dir: File

    private fun mesh(name: String, surface: String, asks: Boolean = true, z: Float = 0f) = GameObject(name)
        .addComponent(Transform(Vector3f(0f, 1f, z)))
        .addComponent(RenderComponent(material = Material(surface = surface), receiveTrails = asks))

    private val upper = mesh("Upper", "snow")
    private val lower = mesh("Lower", "snow", z = 4f)
    private val ice = mesh("Ice", "ice", z = 8f)
    private val kicker = mesh("Kicker", "snow", asks = false, z = 12f)
    private val terrain = GameObject("Valley").addComponent(Transform()).addComponent(
        TerrainComponent(sizeMetres = 64f, chunkQuads = 16, recipe = TerrainPreset.FLAT.recipe()).apply {
            layers.replaceAll { it.copy(surface = "snow") }
            runtime.ensureBuilt(key(1L), parallel = false)
        },
    )

    /** The meshes one after the other along z, 4 m each, 1 m above a terrain that goes on beyond them. */
    private val queries = object : ScenePhysicsQueries {
        override fun raycast(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?): PhysicsHit? {
            val mesh = listOf(upper, lower, ice, kicker).getOrNull(Math.floorDiv(from.z.toInt(), 4))
            val y = if (mesh == null) 0f else 1f
            if (from.y < y || to.y > y) return null
            return PhysicsHit(mesh ?: terrain, Vector3f(from.x, y, from.z), Vector3f(0f, 1f, 0f), 0f)
        }
        override fun raycastAll(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?) =
            listOfNotNull(raycast(from, to, layerMask, excludeBody))
        override fun shapeCast(
            shape: ColliderShape, from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?,
        ): PhysicsHit? = null
        override fun overlap(
            shape: ColliderShape, position: Vector3f, rotation: Quaternionf, layerMask: Int,
            excludeBody: IPhysicsBody3D?,
        ) = emptyList<GameObject>()
    }

    private val scene = Scene("Run")
    private val meshTrails get() = scene.meshTrails.store
    private val terrainTrails get() = terrain.requireComponent<TerrainComponent>().runtime.trails

    private fun ride(from: Float, to: Float, y: Float) {
        val sled = GameObject("Sled").addComponent(Transform(Vector3f(0f, y, from)))
            .addComponent(
                TrailWriterComponent(wheels = true, wheelHalfTrack = 0f, wheelHalfBase = 0f, wheelRadius = 0.13f),
            )
        val surfaces = SurfaceQueries()
        val manager = SystemManager().apply { addSystem(TrailStampSystem(queries, surfaces)); start() }
        listOf(upper, lower, ice, kicker, terrain, sled).forEach { scene.addChild(it) }
        manager.loadScene(scene)
        scene.isRunning = true
        surfaces.refresh(listOf(terrain), null, 0f)
        val transform = sled.requireComponent<Transform>()
        var z = from
        while (z <= to) {
            transform.translation.z = z
            transform.worldMatrix.translation(0f, y, z)
            manager.update(1f / 60f)
            z += 0.25f
        }
    }

    @Test
    fun AGrooveCrossesFromOneMeshToTheNext_AndOnlyTheOnesThatTakeTrailsKeepIt() {
        ride(0.5f, 15.5f, y = 1f)
        for (z in listOf(1f, 3.9f, 4.1f, 7.5f)) {
            assertTrue(meshTrails.depthAt(0f, z) > 0.04f, "snow at $z: ${meshTrails.depthAt(0f, z)}")
        }
        assertEquals(0f, meshTrails.depthAt(0f, 10f), "ice")
        assertEquals(0f, meshTrails.depthAt(0f, 14f), "a mesh that does not ask")
        assertEquals(0, terrainTrails.tileCount, "the terrain below stays untouched")
    }

    @Test
    fun OnTerrain_TheTrailGoesIntoTheTerrainOnly() {
        ride(17f, 20f, y = 0f)
        assertTrue(terrainTrails.depthAt(0f, 18.5f) > 0.04f)
        assertEquals(0, meshTrails.tileCount)
    }

    @Test
    fun AMeshThatCanMoveOrIsSeeThrough_TakesNone() {
        assertTrue(MeshTrails.asks(upper))
        lower.addComponent(RigidBody3D(bodyType = BodyType.Kinematic))
        assertFalse(MeshTrails.asks(lower))
        val glass = Material(surface = "snow", alphaMode = AlphaMode.BLEND)
        kicker.addComponent(RenderComponent(material = glass, receiveTrails = true))
        assertFalse(MeshTrails.asks(kicker))
    }

    private fun run(at: Float = 0f) = Scene("Run").also {
        it.guid = scene.guid
        it.addChild(mesh("Upper", "snow", z = at))
        it.addChild(mesh("Lower", "snow", z = 4f))
        it.addChild(mesh("Ice", "ice", z = 8f))
    }

    @Test
    fun ASaveKeepsThem_UntilAMeshMoves() {
        ride(0.5f, 7f, y = 1f)
        val saves = GameSaves(SaveGameStore(dir))
        saves.save("slot", scene)

        val fresh = run()
        assertTrue(saves.load("slot", fresh))
        assertEquals(meshTrails.tileCount, fresh.meshTrails.store.tileCount)
        assertEquals(meshTrails.depthAt(0f, 5f), fresh.meshTrails.store.depthAt(0f, 5f))
        assertTrue(fresh.meshTrails.time > 0f, "fading goes on from when it was saved")

        val moved = run(at = 0.5f)
        saves.load("slot", moved)
        assertEquals(0, moved.meshTrails.store.tileCount)
    }

    @Test
    fun SavingACleanScene_DropsTheTrailsOfTheSaveBefore() {
        ride(0.5f, 7f, y = 1f)
        val saves = GameSaves(SaveGameStore(dir))
        val section = SaveSections.meshTrails(scene.guid)
        val save = saves.capture(scene)
        save[section].orFail()
        assertNull(saves.capture(run(), save)[section])
        saves.apply(SaveGame(), scene)
        assertEquals(0, meshTrails.tileCount, "a save without trails")
    }

    @Test
    fun AFullStore_DropsTheOldTrailsFarFromTheRacers() {
        val trails = MeshTrails()
        trails.store.budgetBytes = 2L * 1024 * 1024
        val sink = trails.sinkOn(SurfaceTypes.SNOW).orFail()
        for (i in 0 until 120) {
            trails.update(1f, TrailDecay.SURFACE)
            sink.stamp(2f, i * 4f + 2f, 2f, i * 4f + 2f, 0.13f, 1f, TrailStampKind.WHEEL)
        }
        assertTrue(trails.overBudget)
        trails.enforceBudget(floatArrayOf(0f, 2f), 1)
        assertTrue(trails.store.bytes <= 1024L * 1024)
        assertTrue(trails.store.depthAt(2f, 2f) > 0f, "a racer is there")
        assertTrue(trails.store.depthAt(2f, 478f) > 0f, "the newest")
        assertEquals(0f, trails.store.depthAt(2f, 202f), "old and far")
    }
}
