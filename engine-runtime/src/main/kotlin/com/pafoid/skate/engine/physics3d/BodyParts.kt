package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.getComponent

/** True when a body attached to [partOf] ([IPhysics3D.attachPart]) is a part of the body [owner] owns. */
internal fun isPartOf(owner: GameObject?, partOf: GameObject?): Boolean = partOf != null && partOf === owner

/** A character under its own power: what a corpse lets through. */
internal fun isWalker(owner: GameObject?): Boolean =
    owner?.getComponent<CharacterBody3D>() != null || owner?.getComponent<PlayerController>() != null

/**
 * The object whose body [go]'s ragdoll bones are parts of: itself, or the nearest parent that is a character or a
 * dynamic body. A static or kinematic parent (a floor, a lift) is not: the ragdoll must land on it.
 */
internal fun ragdollBodyOwner(go: GameObject): GameObject {
    if (go.getComponent<CharacterBody3D>() != null || go.getComponent<RigidBody3D>() != null) return go
    return generateSequence(go.parent) { it.parent }.firstOrNull {
        it.getComponent<CharacterBody3D>() != null || it.getComponent<RigidBody3D>()?.bodyType == BodyType.Dynamic
    } ?: go
}
