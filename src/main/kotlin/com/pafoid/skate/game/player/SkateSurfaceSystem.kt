package com.pafoid.skate.game.player

import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.findMountObject
import com.pafoid.skate.engine.gameplay.ground.GroundQueries
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.terrain.surface.SurfaceQueries
import com.pafoid.skate.engine.terrain.surface.SurfaceType
import org.joml.Vector3f
import kotlin.reflect.KClass

/** Keeps a skater's [SkateStateComponent.groundSurface] (GPL-49). Pure: the hit under it in, the surface out. */
object SkateGroundSurface {

    /**
     * Feeds the [hit] under [skate] (null: nothing under it, the last surface is kept for the landing) through its
     * border hysteresis; [surfaceOf] names the hit's surface (terrain layer, mesh material or water). Out of the air the
     * new surface counts at once, so a landing on sand is soft at touchdown.
     */
    fun update(skate: SkateStateComponent, hit: PhysicsHit?, surfaceOf: (PhysicsHit) -> SurfaceType) {
        hit ?: return
        val sampled = surfaceOf(hit)
        if (!skate.grounded) skate.surfaceTracker.reset()
        skate.groundSurface = skate.surfaceTracker.update(sampled, hit.point.x, hit.point.z)
    }
}

/**
 * Finds the surface under each skater every frame, before [SkateStateSystem] uses it (GPL-49): under its board while
 * riding, under its feet while walking. The surface is the hit mesh's material surface, or the terrain's dominant layer
 * (or water) from the physics system's [SurfaceQueries].
 */
class SkateSurfaceSystem(
    private val ground: GroundQueries,
    private val surfaces: SurfaceQueries,
) : System() {

    override val runsAfter: List<KClass<out System>> get() = listOf(SkateIntentSystem::class)
    override val runsBefore: List<KClass<out System>> get() = listOf(SkateStateSystem::class)

    private val skaters = query(SkateStateComponent::class, RigidBody3D::class, topLevelOnly = true)
    private val from = Vector3f()
    private val to = Vector3f()

    override fun update(dt: Float) {
        if (!scene.isRunning) return
        skaters.forEach { go ->
            val skater = SkateCharacter.of(go)?.takeIf { it.skate.enabled } ?: return@forEach
            val body = go.getComponent<RigidBody3D>() ?: return@forEach
            val anchor = (if (skater.mounted) findMountObject(scene, skater.rider.mountTargetName, go) else null) ?: go
            val origin = anchor.getComponent<Transform>()?.worldMatrix?.getTranslation(from) ?: return@forEach
            to.set(origin).sub(0f, PROBE_DOWN, 0f)
            origin.add(0f, PROBE_UP, 0f)
            val hit = ground.raycast(origin, to, body.collisionMask, body)
            SkateGroundSurface.update(skater.skate, hit) { synchronized(surfaces) { surfaces.surfaceOf(it) } }
        }
    }

    private companion object {
        /** The probe starts this far above the board or feet and ends this far below them (m). */
        const val PROBE_UP = 0.3f
        const val PROBE_DOWN = 0.6f
    }
}
