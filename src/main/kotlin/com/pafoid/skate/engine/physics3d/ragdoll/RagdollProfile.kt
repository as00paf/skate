package com.pafoid.skate.engine.physics3d.ragdoll

import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * One body of a [RagdollProfile]: a capsule along [bone], reaching the joint of [end].
 *
 * Bone names match with or without a rig prefix (`Hips` finds `mixamorig:Hips`).
 */
@Serializable
data class RagdollBody(
    /** The bone the body follows. */
    var bone: String = "",
    /** The bone whose origin the capsule reaches; empty: the bone's main child (the one with the most descendants). */
    var end: String = "",
    /** Share of the ragdoll's total mass, relative to the other bodies (shares are normalised, so they need not sum to 1). */
    var mass: Float = 1f,
    /** Capsule radius in metres; 0: a fifth of the capsule's length, kept between 2 and 10 cm. */
    var radius: Float = 0f,
)

/** One joint of a [RagdollProfile]: a cone-twist joint at [child]'s origin, between the bodies of [parent] and [child]. */
@Serializable
data class RagdollJoint(
    var parent: String = "",
    var child: String = "",
    /** Swing limits around the two axes across the bone, in degrees. */
    var swing1: Float = DEFAULT_SWING,
    var swing2: Float = DEFAULT_SWING,
    /** Twist limit around the bone, in degrees. */
    var twist: Float = DEFAULT_TWIST,
) {
    companion object {
        /** The limits ragdolls had before profiles (0.6 and 0.3 rad). */
        val DEFAULT_SWING = Math.toDegrees(0.6).toFloat()
        val DEFAULT_TWIST = Math.toDegrees(0.3).toFloat()
    }
}

/**
 * Bone-to-body mapping, mass shares and joint limits of a ragdoll (PHY-34), as data: saved inline on a
 * `RagdollComponent` and as a `*.ragdoll.json` asset ([RagdollProfiles]). [RagdollBuilder] builds from it; an empty
 * profile means "automatic" ([RagdollBuilder.autoProfile]: the [MIXAMO] humanoid for Mixamo rigs, one body per parent
 * bone for any other).
 */
@Serializable
data class RagdollProfile(
    var bodies: MutableList<RagdollBody> = arrayListOf(),
    var joints: MutableList<RagdollJoint> = arrayListOf(),
) {
    val isEmpty: Boolean get() = bodies.isEmpty()

    /** A copy no later edit of this one changes. */
    fun deepCopy() = RagdollProfile(bodies.mapTo(ArrayList()) { it.copy() }, joints.mapTo(ArrayList()) { it.copy() })

    companion object {
        /** The humanoid layout for Mixamo rigs (the one `RagdollBuilder` had in code before PHY-34). */
        val MIXAMO: RagdollProfile
            get() = RagdollProfile(
                arrayListOf(
                    RagdollBody("Hips", "Spine", 0.15f, 0.12f),
                    RagdollBody("Spine", "Spine1", 0.10f, 0.11f),
                    RagdollBody("Spine1", "Spine2", 0.10f, 0.11f),
                    RagdollBody("Spine2", "Neck", 0.10f, 0.12f),
                    RagdollBody("Head", "HeadTop_End", 0.05f, 0.10f),
                    RagdollBody("LeftUpLeg", "LeftLeg", 0.10f, 0.07f),
                    RagdollBody("LeftLeg", "LeftFoot", 0.05f, 0.055f),
                    RagdollBody("RightUpLeg", "RightLeg", 0.10f, 0.07f),
                    RagdollBody("RightLeg", "RightFoot", 0.05f, 0.055f),
                    RagdollBody("LeftArm", "LeftForeArm", 0.05f, 0.045f),
                    RagdollBody("LeftForeArm", "LeftHand", 0.05f, 0.04f),
                    RagdollBody("RightArm", "RightForeArm", 0.05f, 0.045f),
                    RagdollBody("RightForeArm", "RightHand", 0.05f, 0.04f),
                ),
                listOf(
                    "Hips" to "Spine", "Spine" to "Spine1", "Spine1" to "Spine2", "Spine2" to "Head",
                    "Hips" to "LeftUpLeg", "LeftUpLeg" to "LeftLeg",
                    "Hips" to "RightUpLeg", "RightUpLeg" to "RightLeg",
                    "Spine2" to "LeftArm", "LeftArm" to "LeftForeArm",
                    "Spine2" to "RightArm", "RightArm" to "RightForeArm",
                ).mapTo(ArrayList()) { (a, b) -> RagdollJoint(a, b) },
            )
    }
}

/** Reads and writes `*.ragdoll.json` profile assets (PHY-34), kept in the project's Data folder. */
object RagdollProfiles {
    const val EXTENSION = ".ragdoll.json"

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    /** Whether [path] names a ragdoll profile asset. */
    fun isProfile(path: String): Boolean = path.endsWith(EXTENSION, ignoreCase = true)

    fun write(profile: RagdollProfile): String = json.encodeToString(RagdollProfile.serializer(), profile)

    /** The profile in [text], or null when it is not one. */
    fun read(text: String): RagdollProfile? = try {
        json.decodeFromString(RagdollProfile.serializer(), text)
    } catch (e: SerializationException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }
}
