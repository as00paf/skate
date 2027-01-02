package com.pafoid.skate.engine.physics3d.jolt

import com.github.stephengold.joltjni.CharacterVirtual
import com.github.stephengold.joltjni.ShapeRefC
import com.pafoid.skate.engine.physics3d.CharacterDescription
import com.pafoid.skate.engine.physics3d.ShapePart
import org.joml.Vector3f
import kotlin.math.max

/**
 * A capsule standing on the feet. Jolt keeps its padding free below and above it, so it is that much lower than the
 * [described][CharacterDescription] one: with the padding it is as tall.
 */
internal class JoltCapsule(desc: CharacterDescription, crouch: Boolean, padding: Float) {
    private val capsule = desc.capsule(crouch).let { it.copy(height = max(0f, it.height - 2f * padding)) }
    private val center = capsule.height / 2f + capsule.radius
    private val capHeight = center + capsule.height / 2f
    val part = ShapePart(capsule, Vector3f(0f, center, 0f))
    val shape: ShapeRefC = JoltShapes.raised(capsule, center)

    /** What [character] touches with the upper cap meets its head, and is neither ground nor a steep slope. */
    fun supports(character: CharacterVirtual) = character.setSupportingVolume(0f, 1f, 0f, -capHeight)
}

internal class JoltCapsules(val standing: JoltCapsule, val crouching: JoltCapsule)
