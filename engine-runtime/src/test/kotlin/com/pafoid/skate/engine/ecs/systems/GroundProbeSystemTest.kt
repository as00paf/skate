package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.groundStateOf
import com.pafoid.skate.engine.gameplay.ground.GroundQueries
import com.pafoid.skate.engine.physics3d.FakeBodyHandle
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.PhysicsHit
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GroundProbeSystemTest {

    private class FlatFloor(val surface: GameObject? = null, val surfaceNormalY: Float = 1f) : GroundQueries {
        private fun hit(from: Vector3f, to: Vector3f, normalY: Float): PhysicsHit? {
            if (from.y < 0f || to.y > 0f) return null
            return PhysicsHit(surface, Vector3f(from.x, 0f, from.z), Vector3f(0f, normalY, 0f), from.y / (from.y - to.y))
        }

        override fun raycast(from: Vector3f, to: Vector3f, layerMask: Int, exclude: IPhysicsBody3D?): PhysicsHit? = hit(from, to, 1f)

        override fun sphereCast(radius: Float, from: Vector3f, to: Vector3f, layerMask: Int, exclude: IPhysicsBody3D?): PhysicsHit? =
            hit(from, to, surfaceNormalY)
    }

    private class FakeHandle(location: Vector3f) : FakeBodyHandle(location)

    private fun character(height: Float): Pair<Scene, GroundStateComponent> {
        val handle = FakeHandle(Vector3f(0f, height, 0f))
        val body = RigidBody3D(80f).also { it.rawBody = handle }
        val state = GroundStateComponent()
        val scene = Scene("Park").apply { isRunning = true }
        scene.addChild(GameObject("Skater").addComponent(Transform()).addComponent(body).addComponent(state))
        return scene to state
    }

    private fun probe(scene: Scene, queries: GroundQueries) {
        GroundProbeSystem(queries).also { it.init(scene) }.fixedUpdate(1f / 60f)
    }

    @Test
    fun GroundProbe_FeetOnTheFloor_AreStanding() {
        val (scene, state) = character(0.02f)
        probe(scene, FlatFloor())
        assertTrue(state.isGrounded)
        assertEquals(0.02f, state.ground.distance, 1e-4f)
        assertNull(state.groundTag)
    }

    @Test
    fun GroundProbe_FeetHighAbove_AreNotStanding() {
        val (scene, state) = character(2f)
        probe(scene, FlatFloor())
        assertFalse(state.isGrounded)
    }

    @Test
    fun GroundProbe_KeepsThePreviousFramesGroundedFlag() {
        val (scene, state) = character(0.02f)
        val system = GroundProbeSystem(FlatFloor()).also { it.init(scene) }
        system.fixedUpdate(1f / 60f)
        assertFalse(state.wasGrounded)
        system.fixedUpdate(1f / 60f)
        assertTrue(state.wasGrounded)
    }

    @Test
    fun GroundProbe_TagComesFromASurfaceHitFromAbove() {
        val rail = GameObject("Rail").also { it.tag = "GRINDABLE" }
        val (scene, state) = character(0.02f)
        probe(scene, FlatFloor(rail))
        assertEquals("GRINDABLE", state.groundTag)
    }

    @Test
    fun GroundProbe_TagIgnoresASideHit() {
        val rail = GameObject("Rail").also { it.tag = "GRINDABLE" }
        val (scene, state) = character(0.02f)
        probe(scene, FlatFloor(rail, surfaceNormalY = 0.1f))
        assertNull(state.groundTag)
    }

    @Test
    fun GroundProbe_SurfaceComesFromTheMeshMaterialUnderfoot() {
        val roof = GameObject("Roof").addComponent(Transform())
            .addComponent(RenderComponent(material = Material().apply { surface = "metal" }))
        val (scene, state) = character(0.02f)
        probe(scene, FlatFloor(roof))
        assertEquals("metal", state.groundSurface)
    }

    @Test
    fun GroundProbe_SurfaceIsNullOnTerrainOrASideHit() {
        val terrain = GameObject("Terrain").addComponent(Transform()).addComponent(TerrainComponent())
        val (scene, state) = character(0.02f)
        probe(scene, FlatFloor(terrain))
        assertNull(state.groundSurface, "terrain is read at the point by the audio system")

        val roof = GameObject("Roof").addComponent(Transform())
            .addComponent(RenderComponent(material = Material().apply { surface = "metal" }))
        probe(scene, FlatFloor(roof, surfaceNormalY = 0.1f))
        assertNull(state.groundSurface)
    }

    /** Goes down 1 m for each metre along z. */
    private object Slope : GroundQueries {
        override fun raycast(from: Vector3f, to: Vector3f, layerMask: Int, exclude: IPhysicsBody3D?): PhysicsHit? =
            if (from.y < -from.z || to.y > -from.z) {
                null
            } else {
                PhysicsHit(null, Vector3f(from.x, -from.z, from.z), Vector3f(0f, 1f, 1f).normalize(), 0f)
            }

        override fun sphereCast(
            radius: Float, from: Vector3f, to: Vector3f, layerMask: Int, exclude: IPhysicsBody3D?,
        ): PhysicsHit? = raycast(from, to, layerMask, exclude)
    }

    @Test
    fun FallProbe_FindsWhenAnArcMeetsTheGround() {
        val body = RigidBody3D(80f)
        fun seconds(up: Float, along: Float, ground: GroundQueries) =
            FallProbe(ground, -1, body).seconds(Vector3f(0f, 0.05f, 0f), Vector3f(0f, up, along), 0.05f)

        assertEquals(2f * 4f / 9.81f, seconds(4f, 0f, FlatFloor()), 1e-3f)
        assertEquals(2f * (4f + 3f) / 9.81f, seconds(4f, 3f, Slope), 0.05f)
    }

    @Test
    fun FallProbe_WithNoGroundBelow_IsNotANumber() {
        val abovePlane = FallProbe(FlatFloor(), -1, RigidBody3D(80f))
        assertTrue(abovePlane.seconds(Vector3f(0f, -5f, 0f), Vector3f(), 0.1f).isNaN())
    }

    @Test
    fun GroundProbe_TuningFieldsRoundTripThroughTheConfig() {
        val state = GroundStateComponent(stepHeight = 0.7f, snapToGround = false)
        assertEquals(0.7f, state.config.stepHeight)
        assertFalse(state.config.snapToGround)
        val copy = groundStateOf(state.config)
        assertEquals(state.config, copy.config)
    }
}
