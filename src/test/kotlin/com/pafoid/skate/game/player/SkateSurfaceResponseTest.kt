package com.pafoid.skate.game.player

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.ground.GroundQueries
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.terrain.surface.SurfaceQueries
import com.pafoid.skate.engine.ecs.components.FootIkComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.gameplay.CharacterInput
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.MountRequest
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.terrain.surface.SurfaceType
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import com.pafoid.skate.game.input.FakeActions
import org.joml.Vector2f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

/** GPL-49 (REN-44 §5 and §10): sand, snow and ice change how the skater rides, lands and walks. */
class SkateSurfaceResponseTest {
    private val cfg = SkateControllerConfig()
    private val dt = 1f / 60f

    private fun skater(surface: SurfaceType?, mounted: Boolean = true) = SkateCharacter.standalone(cfg).also {
        it.mounted = mounted
        it.skate.groundSurface = surface
    }

    private fun input(
        speed: Float = 0f,
        yaw: Float = 0f,
        velocityYaw: Float = if (speed > 0f) yaw else Float.NaN,
        push: Boolean = false,
        jump: Boolean = false,
        stick: Vector2f = Vector2f(),
        grounded: Boolean = true,
        vertical: Float = 0f,
    ) = CharacterInput(
        move = stick, actions = FakeActions.skate(push = push, ollie = jump), grounded = grounded,
        horizontalSpeed = speed, velocityYaw = velocityYaw, yaw = yaw, verticalSpeed = vertical,
    )

    /** What the body does in this closed loop: the step's velocity and heading become the next frame's input. */
    private class Ride(var speed: Float, var yaw: Float = 0f, var travelYaw: Float = 0f, var mount: MountRequest = MountRequest.NONE)

    private fun SkateCharacter.ride(start: Float, seconds: Float, push: Boolean = false, stick: Vector2f = Vector2f()): Ride {
        val r = Ride(start)
        repeat((seconds / dt).toInt()) {
            val m = update(input(r.speed, r.yaw, if (r.speed > 1e-3f) r.travelYaw else Float.NaN, push = push, stick = stick), dt)
            if (m.mount != MountRequest.NONE) r.mount = m.mount
            if (!mounted) return r
            m.horizontalVelocity?.let { v ->
                r.speed = Vector3f(v.x, 0f, v.z).length()
                if (r.speed > 1e-3f) r.travelYaw = MotionMath.yawOfDirection(v)
            }
            if (m.targetYaw.isFinite()) r.yaw = m.targetYaw
        }
        return r
    }

    // --- REN-44 §10 ---------------------------------------------------------------------------------------------------

    @Test
    fun `board speed decays on sand`() {
        val concrete = skater(SurfaceTypes.PARK_CONCRETE).ride(5f, 1f).speed
        val sandSkater = skater(SurfaceTypes.SAND)
        val sand = sandSkater.ride(5f, 1f).speed
        assertTrue(concrete > 4f, "concrete keeps rolling: $concrete")
        assertTrue(sand < concrete - 1f, "sand slows the board hard: sand $sand, concrete $concrete")
        assertEquals(SkateState.RIDE, sandSkater.current)
    }

    @Test
    fun `carving slides on snow`() {
        fun slip(surface: SurfaceType): Float {
            val r = skater(surface).ride(5f, 0.5f, stick = Vector2f(1f, 0f))
            return Math.toDegrees(abs(MotionMath.wrapAngle(r.travelYaw - r.yaw)).toDouble()).toFloat()
        }
        assertTrue(slip(SurfaceTypes.PARK_CONCRETE) < 0.01f, "concrete grips: the board goes where it points")
        val snow = slip(SurfaceTypes.SNOW)
        assertTrue(snow > 5f, "snow slides: the travel lags the board by $snow°")
        assertTrue(slip(SurfaceTypes.ICE) > snow, "ice slides more than snow")
    }

    @Test
    fun `no push on deep snow`() {
        val snow = skater(SurfaceTypes.SNOW)
        val m = snow.update(input(push = true), dt)
        assertEquals("IDLE", m.state, "standing on snow, push does nothing")
        snow.ride(3f, 0.5f, push = true)
        assertEquals(SkateState.RIDE, snow.current, "rolling on snow, push keeps riding")
        assertTrue(snow.skate.speed < 3f)
        assertEquals("PUSH", skater(SurfaceTypes.CONCRETE).update(input(push = true), dt).state)
        assertFalse(SkateSurfaceResponse.canPush(SurfaceTypes.SNOW))
        assertTrue(SkateSurfaceResponse.canPush(SurfaceTypes.ICE), "ice is pushable, only slippery")
    }

    // --- The rest of §5 -----------------------------------------------------------------------------------------------

    @Test
    fun `below walking speed on sand the skater steps off without a bail`() {
        val b = skater(SurfaceTypes.SAND)
        val r = b.ride(3f, 5f)
        assertEquals(MountRequest.DISMOUNT, r.mount)
        assertFalse(b.mounted)
        assertTrue(r.speed < cfg.surfaceResponse.stepOffSpeed + 0.1f, "stepped off at ${r.speed} m/s")
        assertFalse(b.skate.state == SkateState.BAIL)

        val snow = skater(SurfaceTypes.SNOW)
        snow.update(input(speed = 0.5f), dt)
        assertTrue(snow.mounted, "snow is slow to push on, not to roll: the skater stays on")
    }

    @Test
    fun `a landing on sand or snow is softer`() {
        fun land(surface: SurfaceType, fall: Float): String {
            val b = skater(surface)
            b.update(input(speed = 3f), dt)
            b.update(input(speed = 3f, jump = true), dt)
            b.update(input(speed = 3f, grounded = false, vertical = -fall), cfg.air.minAirTime)
            return b.update(input(speed = 3f, vertical = 0f), dt).state
        }
        val hard = cfg.air.bailImpactSpeed + 1f
        assertEquals("BAIL", land(SurfaceTypes.CONCRETE, hard))
        assertEquals("RIDE", land(SurfaceTypes.SNOW, hard), "snow absorbs the impact")
        assertEquals("RIDE", land(SurfaceTypes.SAND, hard))
        assertEquals("BAIL", land(SurfaceTypes.SNOW, cfg.air.bailImpactSpeed * 2.5f), "not every fall")
        assertEquals(8f, SkateSurfaceResponse.landingImpact(8f, SurfaceTypes.ICE, cfg.surfaceResponse), "ice is hard")
    }

    @Test
    fun `walking is slower in deep snow`() {
        fun walk(surface: SurfaceType): Float {
            val b = skater(surface, mounted = false)
            var speed = 0f
            repeat(120) { speed = b.update(input(speed, stick = Vector2f(0f, 1f)), dt).horizontalVelocity?.length() ?: speed }
            return speed
        }
        val concrete = walk(SurfaceTypes.CONCRETE)
        val snow = walk(SurfaceTypes.SNOW)
        assertTrue(snow < concrete * 0.8f, "snow $snow, concrete $concrete")
        assertEquals(cfg.surfaceResponse.minWalkScale, SkateSurfaceResponse.walkScale(SurfaceTypes.SNOW, cfg.surfaceResponse.copy(walkSlowPerMetre = 100f)))
    }

    @Test
    fun `the riding skater sinks into soft ground, never below the minimum hover`() {
        val b = skater(SurfaceTypes.SAND)
        b.update(input(speed = 3f), dt)
        assertEquals(SurfaceTypes.SAND.sinkDepth, b.rider.sinkDepth, 1e-6f)
        assertEquals(cfg.mount.rideHeight - SurfaceTypes.SAND.sinkDepth, b.rider.hoverHeight, 1e-6f)

        b.skate.groundSurface = SurfaceTypes.SNOW
        b.update(input(), dt)
        assertEquals(MountRiderComponent.MIN_HOVER, b.rider.hoverHeight, 1e-6f, "snow is deeper than the ride height")

        b.mounted = false
        b.update(input(), dt)
        assertEquals(0f, b.rider.sinkDepth, "on foot the board does not hover")
    }

    @Test
    fun WalkingFeet_SinkOnSand_NotOnConcreteOrWhileMounted() {
        val walker = skater(SurfaceTypes.SAND, mounted = false)
        walker.update(input(speed = 1f), dt)
        assertEquals(SurfaceTypes.SAND.sinkDepth, walker.footIk!!.sinkDepth, 1e-6f, "walking feet go into the sand (GPL-59)")
        assertTrue(walker.footIk!!.sinkDepth > 0f)

        walker.skate.groundSurface = SurfaceTypes.CONCRETE
        walker.update(input(speed = 1f), dt)
        assertEquals(0f, walker.footIk!!.sinkDepth, "concrete is hard")

        val rider = skater(SurfaceTypes.SAND)
        rider.update(input(speed = 3f), dt)
        assertEquals(0f, rider.footIk!!.sinkDepth, "on the board the deck lock holds the feet")
        assertTrue(rider.rider.sinkDepth > 0f, "the board sinks instead")

        val off = skater(SurfaceTypes.SAND, mounted = false).apply { skate.surfaceResponse.sinkScale = 0f }
        off.update(input(speed = 1f), dt)
        assertEquals(0f, off.footIk!!.sinkDepth, "the tuning scales it")
    }

    @Test
    fun TheSkaterPrefabsView_CarriesItsFootIk() {
        val parts = SkateCharacter.standalone(cfg)
        val ik = FootIkComponent()
        val go = GameObject("s").addComponent(parts.skate).addComponent(parts.comboState).addComponent(parts.trickInput)
            .addComponent(parts.rider).addComponent(parts.locomotion)
        assertNull(SkateCharacter.of(go)!!.footIk, "the foot IK is optional")
        go.addComponent(ik)
        assertSame(ik, SkateCharacter.of(go)!!.footIk)
    }

    @Test
    fun `an unknown surface or the response turned off rides as before`() {
        val unknown = skater(null).ride(5f, 1f).speed
        val off = skater(SurfaceTypes.SAND).apply { skate.surfaceResponse.enabled = false }.ride(5f, 1f)
        assertEquals(unknown, off.speed, 1e-5f)
        assertEquals(MountRequest.NONE, off.mount)
        assertEquals(5f - cfg.ride.rollingDrag, unknown, 0.05f, "only the ride's own rolling drag")
    }

    // --- Sampling -----------------------------------------------------------------------------------------------------

    @Test
    fun `the surface under the skater changes after a short travel, at once out of the air`() {
        val skate = SkateStateComponent()
        fun hit(x: Float) = PhysicsHit(GameObject("Ground"), Vector3f(x, 0f, 0f), Vector3f(0f, 1f, 0f), 0.5f)
        val sandFrom = 1f
        val surfaceOf = { h: PhysicsHit -> if (h.point.x >= sandFrom) SurfaceTypes.SAND else SurfaceTypes.CONCRETE }

        SkateGroundSurface.update(skate, hit(0f), surfaceOf)
        assertSame(SurfaceTypes.CONCRETE, skate.groundSurface)
        SkateGroundSurface.update(skate, hit(1.05f), surfaceOf)
        assertSame(SurfaceTypes.CONCRETE, skate.groundSurface, "a border is crossed after a short travel")
        SkateGroundSurface.update(skate, hit(1.5f), surfaceOf)
        assertSame(SurfaceTypes.SAND, skate.groundSurface)

        SkateGroundSurface.update(skate, null, surfaceOf)
        assertSame(SurfaceTypes.SAND, skate.groundSurface, "nothing under the board keeps the last surface for the landing")

        skate.grounded = false
        SkateGroundSurface.update(skate, hit(0f), surfaceOf)
        assertSame(SurfaceTypes.CONCRETE, skate.groundSurface, "touching down counts the new surface at once")

        skate.reset()
        assertNull(skate.groundSurface)
    }

    @Test
    fun `the system reads the surface under the board while riding and under the feet while walking`() {
        fun mesh(name: String, surface: String) = GameObject(name).addComponent(Transform())
            .addComponent(RenderComponent(material = Material().apply { this.surface = surface }))
        val sand = mesh("Beach", "sand")
        val snow = mesh("Slope", "snow")
        val scene = Scene("S").apply { isRunning = true }
        // World matrices are TransformSystem's work; set the board's here.
        val board = GameObject("Skateboard").addComponent(Transform().apply { worldMatrix.translation(10f, 0f, 0f) })
        val go = GameObject("Skater").addComponent(Transform()).addComponent(RigidBody3D(80f)).withSkateComponents()
        scene.addChild(board)
        scene.addChild(go)
        val queries = object : GroundQueries {
            override fun raycast(from: Vector3f, to: Vector3f, layerMask: Int, exclude: IPhysicsBody3D?) =
                PhysicsHit(if (from.x > 5f) snow else sand, Vector3f(from.x, 0f, from.z), Vector3f(0f, 1f, 0f), 0.5f)
            override fun sphereCast(radius: Float, from: Vector3f, to: Vector3f, layerMask: Int, exclude: IPhysicsBody3D?) = null
        }
        val system = SkateSurfaceSystem(queries, SurfaceQueries()).also { it.init(scene) }
        val skater = go.skater
        assertEquals(skaterPreset().surfaceResponse, skater.skate.surfaceResponse, "the bundled skater config tunes it")

        system.update(dt)
        assertSame(SurfaceTypes.SAND, skater.skate.groundSurface, "on foot: under the feet")
        skater.rider.mountTargetName = "Skateboard"
        skater.mounted = true
        skater.skate.grounded = false
        system.update(dt)
        assertSame(SurfaceTypes.SNOW, skater.skate.groundSurface, "riding: under the board")
    }

    @Test
    fun `the tuning saves with the skater config and the component`() {
        val tuned = cfg.copy(surfaceResponse = SurfaceResponseTuning(stepOffSpeed = 2f))
        val skater = SkateCharacter.standalone(tuned)
        assertEquals(2f, skater.skate.surfaceResponse.stepOffSpeed)
        assertEquals(tuned.surfaceResponse, skater.config.surfaceResponse)
        skater.skate.surfaceResponse.sinkScale = 0f
        assertEquals(1f, tuned.surfaceResponse.sinkScale, "editing the component leaves the preset alone")
    }
}
