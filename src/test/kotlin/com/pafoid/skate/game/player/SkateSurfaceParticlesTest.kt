package com.pafoid.skate.game.player

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.ground.GroundQueries
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.render.particles.SurfaceParticles
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.terrain.TerrainMacro
import com.pafoid.skate.engine.terrain.surface.SurfaceQueries
import com.pafoid.skate.game.player.SkateSurfaceParticles.Kind
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.cos
import kotlin.math.sin

/** GPL-66: a landing, a sharp turn and a bail raise the surface's particle preset where the board or body touches. */
class SkateSurfaceParticlesTest {
    private val dt = 1f / 60f
    private val scene = Scene("S").apply { isRunning = true }
    private val board = GameObject("Skateboard").addComponent(Transform())
    private val go = GameObject("Skater").addComponent(Transform()).addComponent(RigidBody3D(80f)).withSkateComponents()
    private val skater get() = go.skater
    private var under: GameObject? = mesh("Beach", "sand")
    private val probes = ArrayList<Vector3f>()
    private val queries = object : GroundQueries {
        override fun raycast(from: Vector3f, to: Vector3f, layerMask: Int, exclude: IPhysicsBody3D?) =
            under?.let { probes += Vector3f(from); PhysicsHit(it, Vector3f(from.x, 0f, from.z), Vector3f(0f, 1f, 0f), 0.5f) }
        override fun sphereCast(radius: Float, from: Vector3f, to: Vector3f, layerMask: Int, exclude: IPhysicsBody3D?) = null
    }
    private val system = SkateSurfaceParticlesSystem(queries, { SurfaceQueries.surfaceOfMesh(it.gameObject!!) })

    init {
        scene.addChild(board)
        scene.addChild(go)
        skater.rider.mountTargetName = "Skateboard"
        skater.rider.mounted = true
        system.init(scene)
    }

    private fun mesh(name: String, surface: String) = GameObject(name).addComponent(Transform())
        .addComponent(RenderComponent(material = Material().apply { this.surface = surface }))

    private fun place(x: Float, z: Float) {
        go.getComponent<Transform>()!!.worldMatrix.translation(x, 0.9f, z)
        board.getComponent<Transform>()!!.worldMatrix.translation(x, 0.1f, z)
    }

    private fun frame(state: SkateState, grounded: Boolean = state != SkateState.AIR): List<SkateSurfaceParticlesSystem.Burst> {
        skater.skate.state = state
        skater.skate.grounded = grounded
        system.update(dt)
        return system.started.toList()
    }

    /** What [preset] sets on an emitter at [scale] (and [ground]), to compare with a burst's emitter. */
    private fun expected(preset: String, scale: Float, ground: Vector3f? = null) =
        ParticleEmitter().also { SurfaceParticles.of(preset)!!.applyTo(it, scale, 0, ground) }

    private fun assertPreset(e: ParticleEmitter, preset: String, scale: Float, ground: Vector3f? = null) {
        val x = expected(preset, scale, ground)
        assertEquals(x.burstCount, e.burstCount, "amount")
        assertEquals(x.startColor, e.startColor, "colour")
        assertEquals(x.lifetimeMax, e.lifetimeMax)
        assertTrue(e.runtime.playing || e.runtime.isFinished.not(), "playing")
    }

    @Test
    fun ALanding_RaisesTheSurfacesPuff_WhereTheBoardTouchesDown() {
        place(3f, 4f)
        frame(SkateState.RIDE)
        assertTrue(frame(SkateState.AIR).isEmpty(), "nothing in the air")
        skater.skate.landingImpact = 6f
        val burst = frame(SkateState.RIDE).single()
        assertEquals(Kind.LANDING, burst.kind)
        assertEquals("sand", burst.surface)
        assertEquals(Vector3f(3f, 0f, 4f), burst.point, "the contact under the board")
        assertEquals(1.5f, burst.scale, 1e-6f, "6 m/s x 0.25")
        assertPreset(burst.emitter, "sand_puff", 1.5f)
        assertEquals(Vector3f(3f, 0f, 4f), probes.last().sub(0f, 0.3f, 0f).also { it.y = 0f }, "probed under the board")
        assertEquals(1, system.liveCount)
        assertEquals("SurfaceParticles:sand", scene.children.last().name)

        assertTrue(frame(SkateState.RIDE).isEmpty(), "one burst per touchdown")
        frame(SkateState.AIR)
        skater.skate.landingImpact = 1f
        assertTrue(frame(SkateState.RIDE).isEmpty(), "a soft landing raises nothing")
    }

    @Test
    fun ASharpTurn_SpraysTheSurface_ThenWaitsItsInterval() {
        under = mesh("Slope", "snow")
        // 6 m/s straight down +Z: no turn.
        var x = 0f; var z = 0f; var heading = 0f
        fun move(turn: Float): List<SkateSurfaceParticlesSystem.Burst> {
            heading += turn
            x += sin(heading) * 6f * dt; z += cos(heading) * 6f * dt
            place(x, z)
            return frame(SkateState.RIDE)
        }
        repeat(10) { assertTrue(move(0f).isEmpty(), "riding straight") }
        repeat(10) { assertTrue(move(0.005f).isEmpty(), "a gentle carve (1.8 m/s²)") }

        val bursts = (0 until 40).flatMap { move(0.05f) } // 6 m/s turning 3 rad/s: 18 m/s²
        assertEquals(Kind.TURN, bursts.first().kind)
        assertEquals("snow", bursts.first().surface)
        assertPreset(bursts.first().emitter, "snow_spray", 0.4f)
        // 40 frames is 0.67 s: one burst then one every 0.25 s.
        assertEquals(3, bursts.size)
        assertEquals(Vector3f(x, 0f, z).distance(bursts.last().point) < 1f, true, "at the board")
    }

    @Test
    fun ABail_RaisesTheSurfaceUnderTheBody() {
        under = mesh("Dirt", "dirt")
        place(-2f, 1f)
        frame(SkateState.RIDE)
        val burst = frame(SkateState.BAIL).single()
        assertEquals(Kind.BAIL, burst.kind)
        assertEquals(Vector3f(-2f, 0f, 1f), burst.point)
        assertPreset(burst.emitter, "dirt_kick", skater.skate.surfaceResponse.bailParticleScale)
        assertEquals(0.9f + 0.3f, probes.last().y, 1e-5f, "probed under the body, not the board")
        assertTrue(frame(SkateState.BAIL).isEmpty())
    }

    @Test
    fun NoBurst_WithoutGround_OnASurfaceWithoutParticles_OrWithParticlesOff() {
        frame(SkateState.AIR)
        skater.skate.landingImpact = 6f
        under = null
        assertTrue(frame(SkateState.RIDE).isEmpty(), "nothing under the board")

        under = mesh("Rink", "ice")
        frame(SkateState.AIR)
        assertTrue(frame(SkateState.RIDE).isEmpty(), "ice raises nothing")

        under = mesh("Beach", "sand")
        skater.skate.surfaceResponse.particles = false
        frame(SkateState.AIR)
        assertTrue(frame(SkateState.RIDE).isEmpty(), "turned off in the skater's Surface Response")
        assertEquals(0, system.liveCount, "nothing left playing")
    }

    @Test
    fun OnATerrain_TheDustTakesTheGroundsMacroColour() {
        val terrain = TerrainComponent(sizeMetres = 64f, sampleSpacing = 1f, chunkQuads = 16).apply { applyPreset(TerrainPreset.FLAT) }
        terrain.runtime.ensureBuilt(terrain.key(7L), parallel = false)
        terrain.runtime.macro = TerrainMacro(1, 1, 64f, byteArrayOf(200.toByte(), 40, 30))
        under = GameObject("Terrain").addComponent(Transform()).addComponent(terrain)
        val sand = SkateSurfaceParticlesSystem(queries, { com.pafoid.skate.engine.terrain.surface.SurfaceTypes.SAND }).also { it.init(scene) }
        skater.skate.state = SkateState.AIR
        sand.update(dt)
        skater.skate.state = SkateState.RIDE
        skater.skate.landingImpact = 4f
        sand.update(dt)
        val burst = sand.started.single()
        val red = Vector3f(200 / 255f, 40 / 255f, 30 / 255f)
        assertPreset(burst.emitter, "sand_puff", 1f, red)
        assertNull(SkateSurfaceParticles.groundColor(PhysicsHit(mesh("Box", "sand"), Vector3f(), Vector3f(0f, 1f, 0f), 0f), Vector3f()), "a mesh has no macro colour")
    }

    @Test
    fun TheRules_LandingAmountAndTurnAcceleration() {
        val t = SurfaceResponseTuning()
        assertEquals(0f, SkateSurfaceParticles.landingScale(1.9f, t))
        assertEquals(SkateSurfaceParticles.MIN_SCALE, SkateSurfaceParticles.landingScale(2f, t.copy(particleScalePerImpact = 0.01f)))
        assertEquals(t.maxParticleScale, SkateSurfaceParticles.landingScale(50f, t))
        assertEquals(0f, SkateSurfaceParticles.lateralAccel(Vector3f(0f, 0f, 5f), Vector3f(0f, 0f, 5f), dt), 1e-4f)
        assertEquals(0f, SkateSurfaceParticles.lateralAccel(Vector3f(0.1f, 0f, 0f), Vector3f(0f, 0f, 0.1f), dt), "too slow to turn")
        val turned = Vector3f(sin(0.1f) * 5f, 0f, cos(0.1f) * 5f)
        assertEquals(5f * 0.1f / dt, SkateSurfaceParticles.lateralAccel(Vector3f(0f, 0f, 5f), turned, dt), 0.05f)
    }
}
