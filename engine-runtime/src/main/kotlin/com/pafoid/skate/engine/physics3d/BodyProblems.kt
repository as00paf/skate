package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CapsuleCollider3D
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.Collider3D
import com.pafoid.skate.engine.ecs.components.CompoundHullCollider3D
import com.pafoid.skate.engine.ecs.components.CustomCollider3D
import com.pafoid.skate.engine.ecs.components.CylinderCollider3D
import com.pafoid.skate.engine.ecs.components.MeshCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f

/**
 * Field values no body can be built from, the same on every backend: one that would accept such a value refuses it
 * too, so a scene does not lose bodies when the project changes backend. Each problem names its component and field.
 */
object BodyProblems {
    /** What stops [go]'s [RigidBody3D] from getting a body; empty when nothing does, or when it has none. */
    fun ofBody(go: GameObject): List<String> {
        val body = go.getComponent<RigidBody3D>() ?: return emptyList()
        val problems = ArrayList<String>()
        with(FieldChecks("Rigid Body", problems)) {
            if (body.bodyType == BodyType.Kinematic) notNegative("Mass", body.mass) else finite("Mass", body.mass)
            notNegative("Friction", body.friction)
            finite("Restitution", body.restitution)
            fraction("Linear Damping", body.linearDamping)
            fraction("Angular Damping", body.angularDamping)
            finite("Gravity Scale", body.gravityScale)
            finite("Center of Mass", body.centerOfMass)
            oneLayer("Collision Layer", body.collisionLayer)
        }
        go.components.forEach { if (it is Collider3D) checkCollider(it, problems) }
        checkPose(go, problems)
        return problems
    }

    /** What stops [go]'s [CharacterBody3D] from getting a character; empty when nothing does, or when it has none. */
    fun ofCharacter(go: GameObject): List<String> {
        val character = go.getComponent<CharacterBody3D>() ?: return emptyList()
        val problems = ArrayList<String>()
        with(FieldChecks("Character Body", problems)) {
            finite("Radius", character.radius)
            finite("Height", character.height)
            finite("Crouch Height", character.crouchHeight)
            finite("Mass", character.mass)
            finite("Max Slope Angle", character.maxSlopeAngle)
            finite("Step Height", character.stepHeight)
            finite("Max Strength", character.maxStrength)
            finite("Gravity Scale", character.gravityScale)
            oneLayer("Collision Layer", character.collisionLayer)
        }
        checkPose(go, problems)
        return problems
    }

    /** One message per object of [scene] that gets no body or character, naming its path. */
    fun inScene(scene: Scene): List<String> = ArrayList<String>().also { collect(scene, "", it) }

    /** The message for the object at [path] left without physics because of [problems]. */
    fun message(path: String, problems: List<String>): String = "'$path' has no physics: ${problems.joinToString("; ")}"

    private fun collect(parent: GameObject, prefix: String, out: MutableList<String>) {
        for (child in parent.children) {
            val path = prefix + child.name
            val problems = (ofBody(child) + ofCharacter(child)).distinct()
            if (problems.isNotEmpty()) out += message(path, problems)
            collect(child, "$path/", out)
        }
    }

    private fun checkCollider(collider: Collider3D, problems: MutableList<String>) {
        val checks = FieldChecks(nameOf(collider), problems)
        checks.finite("Offset", collider.offset)
        when (collider) {
            is BoxCollider3D -> {
                checks.notNegative("Half Extents", collider.halfExtents)
                checks.positive("Margin", collider.margin)
            }
            is CapsuleCollider3D -> {
                checks.positive("Radius", collider.radius)
                checks.notNegative("Height", collider.height)
                checks.axis("Axis", collider.axis)
            }
            is CylinderCollider3D -> {
                checks.positive("Radius", collider.radius)
                checks.notNegative("Height", collider.height)
                checks.axis("Axis", collider.axis)
                checks.positive("Margin", collider.margin)
            }
            is CustomCollider3D -> checks.finite("Hull Points", collider.hullPoints)
            is CompoundHullCollider3D -> checks.finite("Hulls", collider.hulls.flatten())
            is MeshCollider3D -> checks.finite("Vertices", collider.vertices)
        }
    }

    private fun nameOf(collider: Collider3D): String = when (collider) {
        is BoxCollider3D -> "Box Collider"
        is CapsuleCollider3D -> "Capsule Collider"
        is CylinderCollider3D -> "Cylinder Collider"
        is CustomCollider3D -> "Custom Collider"
        is CompoundHullCollider3D -> "Compound Hull Collider"
        is MeshCollider3D -> "Mesh Collider"
        else -> collider::class.simpleName.orEmpty()
    }

    private fun checkPose(go: GameObject, problems: MutableList<String>) {
        val pose = WorldPose.of(go)
        with(FieldChecks("Transform", problems)) {
            finite("Position", pose.position)
            finite("Scale", pose.scale)
            if (!pose.rotation.isFinite) problem("Rotation", "is not a finite number")
        }
    }
}

private class FieldChecks(private val component: String, private val problems: MutableList<String>) {
    fun problem(field: String, text: String) {
        problems += "$component > $field $text"
    }

    fun finite(field: String, value: Float) {
        if (!value.isFinite()) problem(field, "is $value, it must be a finite number")
    }

    fun finite(field: String, value: Vector3f) {
        if (!value.isFinite) problem(field, "is ${text(value)}, it must be finite numbers")
    }

    fun finite(field: String, points: List<Vector3f>) {
        points.firstOrNull { !it.isFinite }?.let { finite(field, it) }
    }

    fun positive(field: String, value: Float) {
        finite(field, value)
        if (value.isFinite() && value <= 0f) problem(field, "is $value, it must be above 0")
    }

    fun notNegative(field: String, value: Float) {
        finite(field, value)
        if (value.isFinite() && value < 0f) problem(field, "is $value, it must not be negative")
    }

    fun notNegative(field: String, value: Vector3f) {
        if (!value.isFinite) {
            finite(field, value)
        } else if (value.x < 0f || value.y < 0f || value.z < 0f) {
            problem(field, "is ${text(value)}, it must not be negative")
        }
    }

    fun fraction(field: String, value: Float) {
        if (value !in 0f..1f) problem(field, "is $value, it must be from 0 to 1")
    }

    fun axis(field: String, value: Int) {
        if (value !in 0..2) problem(field, "is $value, it must be 0, 1 or 2")
    }

    fun oneLayer(field: String, bits: Int) {
        val count = bits.countOneBits()
        val layers = if (count == 0) "no layer" else "$count layers"
        if (!CollisionLayers.isSingle(bits)) problem(field, "has $layers, it must have exactly one")
    }
}

private fun text(v: Vector3f) = "(${v.x}, ${v.y}, ${v.z})"
