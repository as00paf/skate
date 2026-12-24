package com.pafoid.skate.engine.gameplay.vehicle

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.EmissionShape
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.TyreEffectsComponent
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.WheelConfig
import com.pafoid.skate.engine.ecs.components.WheelState
import com.pafoid.skate.engine.ecs.systems.ParticleBurstPool
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.physics3d.isActiveInHierarchy
import com.pafoid.skate.engine.render.marks.MarkStrip
import com.pafoid.skate.engine.render.particles.DustPreset
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import org.joml.Vector3f
import kotlin.math.ceil
import kotlin.reflect.KClass

/** What each wheel of one vehicle is laying in [scene]. */
internal class TyreTracks(val scene: Scene, vehicle: VehicleComponent) {
    class Wheel(val strip: MarkStrip) {
        val slip = TyreSlip()
        var smoke: ParticleBurstPool.Burst? = null
        var smokeRun = 0
        var preset: DustPreset? = null
    }

    val wheels = vehicle.wheels.map { Wheel(scene.surfaceMarks.strip(it.width.coerceAtLeast(MIN_WIDTH))) }

    private companion object {
        const val MIN_WIDTH = 0.01f
    }
}

/**
 * Lays the tyre marks and raises the smoke of every [TyreEffectsComponent]. A wheel keeps one emitter from the pool
 * while it smokes, and takes another when the surface changes, because an emitter's colours are those of its live
 * particles too. At most [maxLive] emitters at once.
 */
class TyreEffectsSystem(maxLive: Int = MAX_LIVE) : System() {
    override val phase: SystemPhase get() = SystemPhase.FIXED_UPDATE

    override val runsInEditMode: Boolean get() = true

    override val runsAfter: List<KClass<out System>> get() = listOf(PhysicsSystem::class)

    private val vehicles = query(TyreEffectsComponent::class, VehicleComponent::class, RigidBody3D::class)
    private val smoke = ParticleBurstPool(SMOKE_NAME, maxLive)
    private val source = Vector3f()
    private var seed = 1

    override fun fixedUpdate(fixedDt: Float) {
        if (!smoke.update(scene, fixedDt)) return
        vehicles.forEach { if (it.isActiveInHierarchy()) step(it, fixedDt) }
    }

    private fun step(go: GameObject, dt: Float) {
        val effects = go.requireComponent<TyreEffectsComponent>()
        val vehicle = go.requireComponent<VehicleComponent>()
        if (!effects.enabled || !vehicle.enabled || vehicle.wheelStates.size != vehicle.wheels.size) return
        val velocity = go.requireComponent<RigidBody3D>().linearVelocity
        val tracks = tracksOf(effects, vehicle)
        for ((i, config) in vehicle.wheels.withIndex()) {
            if (config.runner) continue
            val state = vehicle.wheelStates[i]
            val wheel = tracks.wheels[i]
            show(wheel, config, state, wheel.slip.level(state, config.radius, velocity, effects, dt), effects)
        }
    }

    private fun tracksOf(effects: TyreEffectsComponent, vehicle: VehicleComponent): TyreTracks =
        effects.tracks?.takeIf { it.scene === scene && it.wheels.size == vehicle.wheels.size }
            ?: TyreTracks(scene, vehicle).also { effects.tracks = it }

    private fun show(
        wheel: TyreTracks.Wheel, config: WheelConfig, state: WheelState, level: Float, effects: TyreEffectsComponent,
    ) {
        val effect = TyreEffects.of(state.contactSurface?.let(SurfaceTypes::get) ?: SurfaceTypes.DEFAULT)
        wheel.strip.add(state.contactPoint, state.contactNormal, level * effect.marks * effects.markDarkness)
        val preset = effect.particles
        val amount = level * effects.smoke
        if (preset != null && amount > 0f && !config.steerable) raise(wheel, preset, state, amount)
    }

    private fun raise(wheel: TyreTracks.Wheel, preset: DustPreset, state: WheelState, amount: Float) {
        state.contactPoint.fma(SOURCE_HEIGHT, state.contactNormal, source)
        val held = wheel.smoke?.takeIf { wheel.preset === preset && smoke.follow(it, wheel.smokeRun, source) }
        val burst = held ?: start(wheel, preset, state) ?: return
        val emitter = burst.emitter
        emitter.emissionRate = preset.count * amount
        emitter.maxParticles = maxOf(emitter.maxParticles, ceil(emitter.emissionRate * preset.lifetimeMax).toInt())
        emitter.runtime.time = 0f
        emitter.runtime.playing = true
    }

    private fun start(wheel: TyreTracks.Wheel, preset: DustPreset, state: WheelState): ParticleBurstPool.Burst? {
        wheel.smoke = null
        val burst = smoke.acquire() ?: return null
        burst.emitter.apply {
            preset.applyTo(this, 1f, seed++)
            burstCount = 0
            duration = HOLD_SECONDS
            shape = EmissionShape.CONE
            shapeRadius = SOURCE_RADIUS
            coneAngle = SPREAD
        }
        smoke.start(scene, burst, state.contactSurface ?: SurfaceTypes.DEFAULT.id, source, up = state.contactNormal)
        burst.emitter.play()
        wheel.smoke = burst
        wheel.smokeRun = burst.run
        wheel.preset = preset
        return burst
    }

    override fun destroy() {
        smoke.destroy()
        super.destroy()
    }

    companion object {
        const val MAX_LIVE = 32

        /** Its emitters are named `TyreSmoke:<surface>`. */
        const val SMOKE_NAME = "TyreSmoke"

        /** An emitter stops by itself this long after its wheel last slipped. */
        private const val HOLD_SECONDS = 0.1f
        private const val SOURCE_HEIGHT = 0.1f
        private const val SOURCE_RADIUS = 0.15f

        /** Degrees from the ground's normal. */
        private const val SPREAD = 70f
    }
}
