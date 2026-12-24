package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.animation.hold.HoldMotion
import com.pafoid.skate.engine.animation.hold.WeaponHold
import com.pafoid.skate.engine.ecs.GameObject
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.jvm.Transient as JvmTransient

/**
 * Poses the arms of an animated humanoid on the weapon its character has in hand: aim, recoil, reload, throw, and no
 * weapon at all. The weapon models are this object's children with a [HeldWeaponComponent].
 *
 * On the character's own body it is what others see. With [firstPerson], on an extra body under the character, it is
 * what the player sees of themselves: only the arms draw, fixed to the character's first-person camera, and only while
 * that camera is in use.
 */
@Serializable
class WeaponPoseComponent(
    var firstPerson: Boolean = false,
) : Component() {
    @Transient
    @JvmTransient
    val hold = WeaponHold()

    @Transient
    @JvmTransient
    val motion = HoldMotion()

    /** The model in hand, null with none. */
    @Transient
    @JvmTransient
    var inHand: GameObject? = null
        internal set
}
