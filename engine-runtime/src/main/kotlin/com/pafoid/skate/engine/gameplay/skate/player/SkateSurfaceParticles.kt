package com.pafoid.skate.engine.gameplay.skate.player
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Nesting
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.ParticleBurstPool
import com.pafoid.skate.engine.ecs.systems.SkateBailCrater
import com.pafoid.skate.engine.ecs.systems.SkateStateSystem
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.findMountObject
import com.pafoid.skate.engine.gameplay.ground.GroundQueries
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.render.particles.SurfaceParticles
import com.pafoid.skate.engine.terrain.surface.SurfaceType
import org.joml.Vector3f
import java.util.IdentityHashMap
import kotlin.reflect.KClass

object SkateSurfaceParticles {

    enum class Kind { LANDING, TURN, BAIL }

    /** A multiple of the preset's amount; 0 below the tuning's threshold. */
    fun landingScale(impact: Float, t: SurfaceResponseTuning): Float =
        if (impact < t.landingParticleImpact) 0f else (impact * t.particleScalePerImpact).coerceIn(MIN_SCALE, t.maxParticleScale)

    /** m/s²: the speed times the turn rate of its direction. 0 when either is too slow to have a direction. */
    fun lateralAccel(before: Vector3f, now: Vector3f, dt: Float): Float {
        if (dt <= 0f) return 0f
        val a = Vector3f(before.x, 0f, before.z)
        val b = Vector3f(now.x, 0f, now.z)
        if (a.length() < STILL || b.length() < STILL) return 0f
        return b.length() * a.angle(b) / dt
    }

    fun sharpTurn(lateral: Float, t: SurfaceResponseTuning): Boolean = lateral >= t.turnParticleAccel

    /** The terrain's macro colour (pale beach sand, red desert sand); null when the hit is not a terrain with a macro map. */
    fun groundColor(hit: PhysicsHit, out: Vector3f): Vector3f? {
        val go = hit.gameObject ?: return null
        val runtime = go.getComponent<TerrainComponent>()?.runtime ?: return null
        val macro = runtime.macro ?: return null
        val layout = runtime.layout ?: return null
        val m = go.getComponent<Transform>()?.worldMatrix
        val x = hit.point.x - (m?.m30() ?: 0f)
        val z = hit.point.z - (m?.m32() ?: 0f)
        return SurfaceParticles.macroColorAt(macro, layout, x, z, out)
    }

    /** Multiple of the preset's amount. */
    const val MIN_SCALE = 0.25f

    /** m/s: slower, the travel has no direction to turn. */
    const val STILL = 0.5f
}

/**
 * The ground is probed only on landing, sharp turn and bail frames. Bursts are runtime-only (never saved), pooled, at
 * most [maxLive] at once.
 */
class SkateSurfaceParticlesSystem(
    private val ground: GroundQueries,
    private val surfaceOf: (PhysicsHit) -> SurfaceType,
    maxLive: Int = MAX_LIVE,
) : System() {
    override val runsInEditMode: Boolean get() = true

    override val runsAfter: List<KClass<out System>> get() = listOf(SkateStateSystem::class)

    /** Tests, debugging. */
    data class Burst(val kind: SkateSurfaceParticles.Kind, val surface: String, val point: Vector3f, val scale: Float, val emitter: ParticleEmitter)

    private class Track(var state: SkateState?, val position: Vector3f = Vector3f(), val velocity: Vector3f = Vector3f(), var moved: Int = 0, var cooldown: Float = 0f)

    private val skaters = query(
        SkateStateComponent::class, RigidBody3D::class, Transform::class,
        nesting = Nesting.OUTERMOST,
    )
    private val tracks = IdentityHashMap<GameObject, Track>()
    private val bursts = ParticleBurstPool("SurfaceParticles", maxLive)
    private var seed = 0

    val started = ArrayList<Burst>()

    val liveCount: Int get() = bursts.liveCount

    override fun init(scene: Scene) {
        super.init(scene)
        tracks.clear()
    }

    override fun update(dt: Float) {
        started.clear()
        if (!bursts.update(scene, dt)) { tracks.clear(); return }
        skaters.forEach { go ->
            val skater = SkateCharacter.of(go)?.takeIf { it.skate.enabled } ?: return@forEach
            val position = go.worldPosition
            val track = tracks.getOrPut(go) { Track(null) }
            val velocity = if (track.moved > 0 && dt > 0f) Vector3f(position).sub(track.position).div(dt) else null
            val lateral = if (velocity != null && track.moved > 1) SkateSurfaceParticles.lateralAccel(track.velocity, velocity, dt) else 0f
            val before = track.state
            val state = skater.skate.state
            val t = skater.skate.surfaceResponse
            track.cooldown -= dt
            if (t.particles && before != null) {
                when {
                    SkateBailCrater.entered(before, state) -> burst(go, skater, SkateSurfaceParticles.Kind.BAIL, t.bailParticleScale)
                    before == SkateState.AIR && state != SkateState.AIR -> {
                        val scale = SkateSurfaceParticles.landingScale(skater.skate.landingImpact, t)
                        if (scale > 0f) burst(go, skater, SkateSurfaceParticles.Kind.LANDING, scale)
                    }
                    skater.mounted && BoardSurfaceEvents.rolling(state, skater.skate.grounded) &&
                        track.cooldown <= 0f && SkateSurfaceParticles.sharpTurn(lateral, t) -> {
                        if (burst(go, skater, SkateSurfaceParticles.Kind.TURN, t.turnParticleScale)) track.cooldown = t.turnParticleInterval
                    }
                }
            }
            track.state = state
            track.position.set(position)
            velocity?.let { track.velocity.set(it) }
            track.moved++
        }
    }

    /** False when nothing is under it or it raises nothing. */
    private fun burst(go: GameObject, skater: SkateCharacter, kind: SkateSurfaceParticles.Kind, scale: Float): Boolean {
        if (bursts.isFull) return false
        val anchor = (if (skater.mounted && kind != SkateSurfaceParticles.Kind.BAIL) findMountObject(scene, skater.rider.mountTargetName, go) else null) ?: go
        val origin = anchor.worldPosition
        val body = go.getComponent<RigidBody3D>()
        val hit = ground.raycast(Vector3f(origin).add(0f, PROBE_UP, 0f), Vector3f(origin).sub(0f, PROBE_DOWN, 0f), body?.collisionMask ?: -1, body)
            ?: return false
        val surface = surfaceOf(hit)
        val l = bursts.acquire() ?: return false
        val color = SkateSurfaceParticles.groundColor(hit, Vector3f())
        if (!SurfaceParticles.emit(l.emitter, surface, scale, seed++, color)) {
            bursts.release(l)
            return false
        }
        bursts.start(scene, l, surface.id, hit.point)
        started += Burst(kind, surface.id, Vector3f(hit.point), scale, l.emitter)
        return true
    }

    override fun destroy() {
        bursts.destroy()
        super.destroy()
    }

    companion object {
        const val MAX_LIVE = 12

        /** Metres above and below the board or body. */
        private const val PROBE_UP = 0.3f
        private const val PROBE_DOWN = 1.2f
    }
}
