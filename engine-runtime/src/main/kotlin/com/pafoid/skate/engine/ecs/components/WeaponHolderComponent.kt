package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.gameplay.weapons.WeaponState
import com.pafoid.skate.engine.gameplay.weapons.Weapons
import com.pafoid.skate.engine.input.InputActionRef
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.jvm.Transient as JvmTransient

/**
 * The weapons an object carries and the one in hand. Reserve ammo is the weapon's ammo item in the object's
 * [InventoryComponent]; [magazines] holds the rounds loaded in each weapon (a missing entry is a full magazine).
 * The player aims from the eye along the character's aim (the camera's, with the first-person camera).
 */
@Suppress("LongParameterList") // Every field is a serialized inspector property.
@Serializable
class WeaponHolderComponent(
    val weapons: MutableList<String> = mutableListOf(),
    @Range(min = 0.0, max = 64.0) var active: Int = 0,
    /** Metres above the object's origin where shots start. */
    @Range(min = -10.0, max = 10.0) var eyeHeight: Float = 1.6f,
    @InputActionRef var fireAction: String = Weapons.FIRE,
    @InputActionRef var reloadAction: String = Weapons.RELOAD,
    @InputActionRef var nextAction: String = Weapons.NEXT,
    @InputActionRef var previousAction: String = Weapons.PREVIOUS,
    val magazines: MutableMap<String, Int> = linkedMapOf(),
    /** The weapon in hand is left on the ground as a pickup when its character dies. */
    var dropOnDeath: Boolean = true,
    /** Held, it brings the weapon in hand up to aim; with a remote charge in hand, it sets the charges off. */
    @InputActionRef var aimAction: String = Weapons.AIM,
) : Component() {
    @Transient
    @JvmTransient
    val states: MutableMap<String, WeaponState> = linkedMapOf()

    @Transient
    @JvmTransient
    var firePressed = false
        private set

    @Transient
    @JvmTransient
    var fireHeld = false
        private set

    @Transient
    @JvmTransient
    var reloadRequested = false
        private set

    @Transient
    @JvmTransient
    var detonateRequested = false
        private set

    @Transient
    @JvmTransient
    var switchTo = NO_SWITCH
        private set

    val activeId: String? get() = weapons.getOrNull(active)

    /** For scripts and AI: shoots on the next update as a trigger press; [hold] keeps it held for automatic weapons. */
    fun requestFire(hold: Boolean = false) {
        firePressed = true
        fireHeld = hold
    }

    fun requestReload() {
        reloadRequested = true
    }

    /** Sets off every remote charge its character has out, whatever is in hand. */
    fun requestDetonate() {
        detonateRequested = true
    }

    /** Index into [weapons]; out of range is ignored. */
    fun requestSwitch(index: Int) {
        switchTo = index
    }

    internal fun consumeRequests() {
        firePressed = false
        reloadRequested = false
        detonateRequested = false
        switchTo = NO_SWITCH
    }

    fun releaseFire() {
        fireHeld = false
    }

    companion object {
        const val NO_SWITCH = -1
    }
}
