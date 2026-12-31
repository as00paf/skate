package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Vector3f
import kotlin.math.acos

/** What a [RigidBodyCharacter] stands on, swept for with a sphere slightly narrower than its capsule. */
internal class CapsuleGround(
    private val world: IPhysics3D,
    private val owner: GameObject,
    private val desc: CharacterDescription,
) {
    var state = CharacterGround.IN_AIR
        private set
    val normal = Vector3f(WORLD_UP)

    /** The body underfoot; null in the air and on what cannot carry a character (another one, a part of one). */
    val body: IRigidBodyHandle? get() = component?.rawBody

    private var standsOn: GameObject? = null
    private var component: RigidBody3D? = null

    fun probe(feet: Vector3f) {
        val hit = sweep(feet)
        if (hit == null || hit.normal.y <= 0f) {
            state = CharacterGround.IN_AIR
            normal.set(WORLD_UP)
            standOn(null)
            return
        }
        normal.set(hit.normal).normalize()
        val slope = acos(normal.y.coerceIn(-1f, 1f))
        state = if (slope <= desc.maxSlopeAngle) CharacterGround.ON_GROUND else CharacterGround.ON_STEEP_GROUND
        standOn(hit.gameObject.takeIf { hit.part == null })
    }

    private fun sweep(feet: Vector3f): PhysicsHit? {
        val radius = desc.radius * RADIUS_FRACTION
        val from = Vector3f(feet).add(0f, desc.radius, 0f)
        val to = Vector3f(feet).add(0f, radius - GROUND_DISTANCE, 0f)
        val sphere = ColliderShape.Capsule(radius, CAPSULE_HEIGHT, 1)
        return world.shapeCast(sphere, from, to, desc.collisionMask, owner.getComponent<CharacterBody3D>())
    }

    /** The component is looked up again only for another object, or when it lost its body. */
    private fun standOn(go: GameObject?) {
        val lostBody = component?.let { it.rawBody == null } ?: false
        if (go === standsOn && !lostBody) return
        standsOn = go
        component = go?.getComponent<RigidBody3D>()
    }

    private companion object {
        /** How far below the feet ground still counts as underfoot, in metres. */
        const val GROUND_DISTANCE = 0.05f
        const val RADIUS_FRACTION = 0.9f
        const val CAPSULE_HEIGHT = 1e-3f
    }
}
