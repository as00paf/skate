package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.animation.hold.HeldGrips
import com.pafoid.skate.engine.animation.hold.PalmGrip
import com.pafoid.skate.engine.gameplay.weapons.WeaponClass
import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * A weapon model a character holds: a child of the object with the [WeaponPoseComponent]. It shows while [weaponId] is
 * in hand, with the hands on its grips. The model's barrel points along +Z and its top along +Y; every point is in
 * metres in the model's space.
 *
 * A grip turned by nothing has its fingers along +Z and its thumb up, the palm facing the other hand.
 */
@Suppress("LongParameterList") // Every field is a serialized inspector property.
@Serializable
class HeldWeaponComponent(
    /** From the game's `.weapons` asset; empty: always in hand, for a character without a Weapon Holder. */
    var weaponId: String = "",
    /** How it is held when [weaponId] is empty; a weapon of the game has its own class. */
    var weaponClass: WeaponClass = WeaponClass.PISTOL,
    /** Where the right palm rests. */
    @Contextual val mainGrip: Vector3f = Vector3f(),
    /** Euler XYZ, degrees. */
    @Contextual val mainGripRotation: Vector3f = Vector3f(),
    /** Off: held in the right hand alone. */
    var twoHanded: Boolean = true,
    /** Where the left palm rests. */
    @Contextual val supportGrip: Vector3f = Vector3f(),
    /** Euler XYZ, degrees. */
    @Contextual val supportGripRotation: Vector3f = Vector3f(),
    /** The point aiming brings in front of the eye. */
    @Contextual val sight: Vector3f = Vector3f(0f, 0.1f, 0f),
    /** Where the left hand goes in a reload. */
    @Contextual val magazine: Vector3f = Vector3f(0f, -0.05f, 0f),
) : Component() {

    fun grips(): HeldGrips = HeldGrips(
        PalmGrip(Vector3f(mainGrip), turned(mainGripRotation)),
        if (twoHanded) PalmGrip(Vector3f(supportGrip), turned(supportGripRotation)) else null,
        Vector3f(sight), Vector3f(magazine),
    )

    private fun turned(degrees: Vector3f): Quaternionf = Quaternionf().rotationXYZ(
        Math.toRadians(degrees.x.toDouble()).toFloat(),
        Math.toRadians(degrees.y.toDouble()).toFloat(),
        Math.toRadians(degrees.z.toDouble()).toFloat(),
    )
}
