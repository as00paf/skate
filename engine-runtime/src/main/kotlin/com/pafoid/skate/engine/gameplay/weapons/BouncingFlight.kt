package com.pafoid.skate.engine.gameplay.weapons

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ProjectileComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import org.joml.Vector3f

internal fun ProjectileComponent.place(go: GameObject, at: Vector3f) {
    position.set(at)
    go.getComponent<Transform>()?.translation?.set(at)
}

internal fun ProjectileComponent.ownerBody(): IPhysicsBody3D? =
    owner?.components?.firstOrNull { it is IPhysicsBody3D } as? IPhysicsBody3D

internal class BouncingFlight(
    private val q: ScenePhysicsQueries?,
    private val go: GameObject,
    private val p: ProjectileComponent,
    private val dt: Float,
) {
    fun fly(direction: Vector3f, next: Vector3f) {
        val ahead = Vector3f(next).fma(SWEEP_MARGIN, direction)
        val hit = q?.raycast(p.position, ahead, ALL_LAYERS, p.ownerBody())
        val clearance = hit?.let { Vector3f(next).sub(it.point).dot(it.normal) } ?: Float.MAX_VALUE
        when {
            hit == null || clearance >= ProjectileMotion.SKIN -> p.place(go, next)
            hit.point.distanceSquared(p.position) <= next.distanceSquared(p.position) -> bounce(hit)
            else -> {
                ProjectileMotion.bounce(p.velocity, hit.normal, p.spec.bounciness, dt)
                p.place(go, next.fma(ProjectileMotion.SKIN - clearance, hit.normal))
            }
        }
        settle()
    }

    private fun settle() {
        if (p.velocity.y > 0f) return
        val below = Vector3f(p.position).sub(0f, ProjectileMotion.SKIN * SETTLE_SHARE, 0f)
        q?.raycast(p.position, below, ALL_LAYERS, p.ownerBody())?.let(::bounce)
    }

    private fun bounce(hit: PhysicsHit) {
        ProjectileMotion.bounce(p.velocity, hit.normal, p.spec.bounciness, dt)
        p.place(go, Vector3f(hit.point).fma(ProjectileMotion.SKIN, hit.normal))
    }

    companion object {
        const val SWEEP_MARGIN = 0.25f
        private const val SETTLE_SHARE = 0.98f
    }
}
