package com.pafoid.skate.game.player

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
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

/** The skater's surface particle rules (GPL-66, REN-64), pure. */
object SkateSurfaceParticles {

    /** What raised a burst. */
    enum class Kind { LANDING, TURN, BAIL }

    /** The burst amount of a landing at [impact] m/s (a multiple of the preset's); 0 below the tuning's threshold. */
    fun landingScale(impact: Float, t: SurfaceResponseTuning): Float =
        if (impact < t.landingParticleImpact) 0f else (impact * t.particleScalePerImpact).coerceIn(MIN_SCALE, t.maxParticleScale)

    /**
     * Sideways acceleration (m/s²) of a travel going from horizontal velocity [before] to [now] in [dt]: the speed times
     * the turn rate of its direction. 0 when either is too slow to have a direction.
     */
    fun lateralAccel(before: Vector3f, now: Vector3f, dt: Float): Float {
        if (dt <= 0f) return 0f
        val a = Vector3f(before.x, 0f, before.z)
        val b = Vector3f(now.x, 0f, now.z)
        if (a.length() < STILL || b.length() < STILL) return 0f
        return b.length() * a.angle(b) / dt
    }

    /** True when a rolling board turns hard enough for a burst ([lateral] m/s²). */
    fun sharpTurn(lateral: Float, t: SurfaceResponseTuning): Boolean = lateral >= t.turnParticleAccel

    /**
     * The terrain's macro colour under [hit] (REN-44 §7: pale beach sand, red desert sand), or null when the hit is not
     * a terrain with a macro map. Writes [out].
     */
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

    /** Smallest burst a landing raises, as a multiple of the preset's amount. */
    const val MIN_SCALE = 0.25f

    /** Slower than this (m/s), the travel has no direction to turn. */
    const val STILL = 0.5f
}

/**
 * Surface particles under the skater (GPL-66, REN-64): a burst of the surface's preset ([SurfaceParticles]) where the
 * board touches down from the air, where it carves a sharp turn, and where the skater bails, tinted by the terrain's
 * ground colour. Amounts and thresholds are the skater's [SurfaceResponseTuning]. The ground is probed only on those
 * frames. Bursts are runtime-only objects (never saved), pooled, at most [maxLive] at once.
 *
 * @param surfaceOf the surface a hit touched (the physics system's `SurfaceQueries.surfaceOf`)
 */
class SkateSurfaceParticlesSystem(
    private val ground: GroundQueries,
    private val surfaceOf: (PhysicsHit) -> SurfaceType,
    private val maxLive: Int = MAX_LIVE,
) : System() {

    override val runsAfter: List<KClass<out System>> get() = listOf(SkateStateSystem::class)

    /** A burst started this frame (tests, debugging). */
    data class Burst(val kind: SkateSurfaceParticles.Kind, val surface: String, val point: Vector3f, val scale: Float, val emitter: ParticleEmitter)

    private class Track(var state: SkateState?, val position: Vector3f = Vector3f(), val velocity: Vector3f = Vector3f(), var moved: Int = 0, var cooldown: Float = 0f)
    private class Live(val go: GameObject, val emitter: ParticleEmitter, var age: Float = 0f)

    private val skaters = query(SkateStateComponent::class, RigidBody3D::class, Transform::class, topLevelOnly = true)
    private val tracks = IdentityHashMap<GameObject, Track>()
    private val live = ArrayList<Live>()
    private val pool = ArrayList<Live>()
    private var owner: Scene? = null
    private var seed = 0

    /** The bursts started by the last [update]. */
    val started = ArrayList<Burst>()

    /** Bursts playing now. */
    val liveCount: Int get() = live.size

    override fun init(scene: Scene) {
        super.init(scene)
        tracks.clear()
    }

    override fun update(dt: Float) {
        started.clear()
        if (owner !== scene) { dropAll(); owner = scene }
        if (!scene.isRunning) { dropAll(); tracks.clear(); return }
        expire(dt)
        skaters.forEach { go ->
            val skater = SkateCharacter.of(go)?.takeIf { it.skate.enabled } ?: return@forEach
            val position = go.getComponent<Transform>()!!.worldMatrix.getTranslation(Vector3f())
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

    /** A burst of the surface under [go]'s board (riding) or body; false when nothing is under it or it raises nothing. */
    private fun burst(go: GameObject, skater: SkateCharacter, kind: SkateSurfaceParticles.Kind, scale: Float): Boolean {
        if (live.size >= maxLive) return false
        val anchor = (if (skater.mounted && kind != SkateSurfaceParticles.Kind.BAIL) findMountObject(scene, skater.rider.mountTargetName, go) else null) ?: go
        val origin = anchor.getComponent<Transform>()?.worldMatrix?.getTranslation(Vector3f()) ?: return false
        val body = go.getComponent<RigidBody3D>()
        val hit = ground.raycast(Vector3f(origin).add(0f, PROBE_UP, 0f), Vector3f(origin).sub(0f, PROBE_DOWN, 0f), body?.collisionMask ?: -1, body)
            ?: return false
        val surface = surfaceOf(hit)
        val l = pool.removeLastOrNull() ?: run {
            val emitter = ParticleEmitter()
            Live(GameObject("SurfaceParticles").addComponent(Transform()).addComponent(emitter).also { it.isRuntimeOnly = true }, emitter)
        }
        val color = SkateSurfaceParticles.groundColor(hit, Vector3f())
        if (!SurfaceParticles.emit(l.emitter, surface, scale, seed++, color)) {
            pool += l
            return false
        }
        l.go.name = "SurfaceParticles:${surface.id}"
        val t = l.go.getComponent<Transform>()!!
        t.translation.set(hit.point)
        t.worldMatrix.translation(hit.point)
        l.age = 0f
        scene.addChild(l.go)
        live += l
        started += Burst(kind, surface.id, Vector3f(hit.point), scale, l.emitter)
        return true
    }

    private fun expire(dt: Float) {
        val it = live.iterator()
        while (it.hasNext()) {
            val l = it.next()
            l.age += dt
            val done = l.go.parent == null || (l.age > MIN_AGE && l.emitter.runtime.isFinished) || l.age > l.emitter.lifetimeMax + GRACE
            if (!done) continue
            it.remove()
            l.go.parent?.removeChild(l.go)
            l.emitter.clear()
            pool += l
        }
    }

    private fun dropAll() {
        for (l in live) {
            l.go.parent?.removeChild(l.go)
            l.emitter.clear()
            pool += l
        }
        live.clear()
    }

    override fun destroy() {
        dropAll()
        pool.clear()
        super.destroy()
    }

    companion object {
        const val MAX_LIVE = 12

        /** The probe starts this far above the board or body and ends this far below it (m). */
        private const val PROBE_UP = 0.3f
        private const val PROBE_DOWN = 1.2f
        private const val MIN_AGE = 0.1f
        private const val GRACE = 0.5f
    }
}
