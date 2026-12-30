package com.pafoid.skate.engine.gameplay.weapons

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.EmissionShape
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.ecs.systems.ParticleBurstPool
import com.pafoid.skate.engine.ecs.systems.ProjectileSystem
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.WeaponSystem
import kotlin.reflect.KClass

/**
 * Shows each [WeaponImpact] with its surface's [ImpactEffects]: particles off the surface and a bullet hole in it,
 * nothing on a character. At most [maxLive] bursts at once; the holes have their own budget.
 */
class ImpactEffectsSystem(events: EventSystem, maxLive: Int = MAX_LIVE) : System() {
    override val runsInEditMode: Boolean get() = true

    override val runsAfter: List<KClass<out System>> get() = listOf(WeaponSystem::class, ProjectileSystem::class)

    private val holders = query(WeaponHolderComponent::class)
    private val pending = ArrayDeque<WeaponImpact>()
    private val bursts = ParticleBurstPool("Impact", maxLive)
    private var prepared: Scene? = null
    private var seed = 1

    val liveCount: Int get() = bursts.liveCount

    init {
        events.subscribe<WeaponImpact> { if (it.surface.isNotEmpty()) pending += it }
    }

    override fun init(scene: Scene) {
        super.init(scene)
        pending.clear()
    }

    override fun update(dt: Float) {
        if (!bursts.update(scene, dt)) {
            pending.clear()
            return
        }
        if (prepared !== scene && holders.entities.isNotEmpty()) {
            prepared = scene
            scene.surfaceMarks.prepareHoles()
        }
        while (true) show(pending.removeFirstOrNull() ?: break)
    }

    private fun show(impact: WeaponImpact) {
        val effect = ImpactEffects.of(impact.surface)
        burst(impact, effect)
        val texture = effect.hole ?: return
        val target = impact.target ?: return
        scene.surfaceMarks.hole(impact.point, impact.normal, HOLE_SIZE, texture, owner = target)
    }

    private fun burst(impact: WeaponImpact, effect: ImpactEffect) {
        if (impact.normal.lengthSquared() == 0f) return
        val burst = bursts.acquire() ?: return
        val emitter = burst.emitter
        effect.particles.applyTo(emitter, 1f, seed++)
        emitter.shape = EmissionShape.CONE
        emitter.shapeRadius = SOURCE_RADIUS
        emitter.coneAngle = effect.spread
        bursts.start(scene, burst, impact.surface, impact.point, up = impact.normal)
        emitter.play()
    }

    override fun destroy() {
        bursts.destroy()
        prepared = null
        super.destroy()
    }

    companion object {
        const val MAX_LIVE = 32

        /** Metres, the side of the whole picture; the hole in its middle is a quarter of it. */
        const val HOLE_SIZE = 0.14f
        private const val SOURCE_RADIUS = 0.02f
    }
}
