package com.pafoid.skate.engine.ecs.systems
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.ground.GroundQueries
import com.pafoid.skate.engine.gameplay.skate.player.SkateCharacter
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.terrain.surface.SurfaceQueries
import com.pafoid.skate.engine.terrain.surface.SurfaceType
import org.joml.Vector3f
import kotlin.reflect.KClass

object SkateGroundSurface {

    /** A null [hit] keeps the last surface for the landing. Out of the air the new surface counts at once, so a landing on sand is soft. */
    fun update(skate: SkateStateComponent, hit: PhysicsHit?, surfaceOf: (PhysicsHit) -> SurfaceType) {
        hit ?: return
        val sampled = surfaceOf(hit)
        if (!skate.grounded) skate.surfaceTracker.reset()
        skate.groundSurface = skate.surfaceTracker.update(sampled, hit.point.x, hit.point.z)
    }
}

/** Under the board while riding, under the feet while walking. */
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
        /** Metres above and below the board or feet. */
        const val PROBE_UP = 0.3f
        const val PROBE_DOWN = 0.6f
    }
}
