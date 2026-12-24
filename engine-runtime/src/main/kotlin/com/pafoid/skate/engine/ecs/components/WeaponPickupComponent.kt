package com.pafoid.skate.engine.ecs.components

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.jvm.Transient as JvmTransient

/**
 * Anything with a [WeaponHolderComponent] within [radius] picks it up: the weapon ([weaponId]) when it does not
 * own it yet, and [ammoCount] of [ammoItem] into its inventory. A weapon it already owns only gives the ammo. What does
 * not fit stays in it, and nothing is taken when nothing fits. After [respawnSeconds] (0 = never) it is there again.
 */
@Serializable
class WeaponPickupComponent(
    var weaponId: String = "",
    var ammoItem: String = "",
    @Range(min = 0.0) var ammoCount: Int = 0,
    @Range(min = 0.1, max = 20.0) var radius: Float = 1.2f,
    @Range(min = 0.0, max = 3600.0) var respawnSeconds: Float = 0f,
) : Component() {
    @Transient
    @JvmTransient
    var respawnLeft = 0f

    /** Ammo still in it after a holder took only what fitted; negative = all of [ammoCount]. */
    @Transient
    @JvmTransient
    var ammoLeft = -1

    /** Rounds in a dropped weapon's magazine; negative = a full one. Someone who owns the weapon takes them as ammo. */
    @Transient
    @JvmTransient
    var loadedRounds = -1
}
