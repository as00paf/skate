package com.pafoid.skate.engine.physics3d.jolt

import com.github.stephengold.joltjni.RVec3
import com.pafoid.skate.engine.physics3d.SqueezeLimit
import org.joml.Vector3f

/** Holds a moved character to what the others can do to it through a loose body ([SqueezeLimit]). */
internal class JoltSqueeze(
    private val characters: Collection<JoltCharacter>,
    private val bodyOf: (Int) -> JoltRigidBodyHandle?,
) {
    private val feet = Vector3f()
    private val none = Vector3f()

    /** Only where it went: Jolt keeps the character's own velocity out of a push, and its height follows the steps. */
    fun hold(character: JoltCharacter) {
        if (characters.size < 2) return
        val height = character.getPosition(feet).y
        if (!character.squeeze.hold(feet, none.zero()) { fastestPusher(character) }) return
        character.character.setPosition(RVec3(feet.x.toDouble(), height.toDouble(), feet.z.toDouble()))
    }

    private fun fastestPusher(pushed: JoltCharacter): Float? = pushed.character.activeContacts
        .filter { it.hadCollision }
        .mapNotNull { bodyOf(it.bodyB) }
        .filter { !it.isCharacterInner && !it.isKinematic && !it.isTrigger }
        .flatMap { body -> characters.filter { it !== pushed && pushes(it, body, pushed) } }
        .maxOfOrNull { it.squeeze.speed }

    private fun pushes(pusher: JoltCharacter, body: JoltRigidBodyHandle, pushed: JoltCharacter): Boolean =
        SqueezeLimit.passesPush(body.mass, pushed.mass, pusher.mass) && pusher.character.hasCollidedWith(body.id)
}
