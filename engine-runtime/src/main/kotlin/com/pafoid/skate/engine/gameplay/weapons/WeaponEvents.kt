package com.pafoid.skate.engine.gameplay.weapons

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.events.GameplayEvent
import org.joml.Vector3f

data class WeaponFired(val holder: GameObject, val weaponId: String, val origin: Vector3f, val direction: Vector3f) :
    GameplayEvent("weapon.fired")

data class WeaponDryFire(val holder: GameObject, val weaponId: String) : GameplayEvent("weapon.dryFire")

data class WeaponReloadStarted(val holder: GameObject, val weaponId: String, val seconds: Float) :
    GameplayEvent("weapon.reloadStarted")

data class WeaponReloadFinished(val holder: GameObject, val weaponId: String, val magazine: Int) :
    GameplayEvent("weapon.reloadFinished")

data class WeaponSwitched(
    val holder: GameObject,
    val weaponId: String,
    val slot: Int,
) : GameplayEvent("weapon.switched")

/** [reserve] is the ammo item's count in the holder's inventory. */
data class AmmoChanged(val holder: GameObject, val weaponId: String, val magazine: Int, val reserve: Int) :
    GameplayEvent("weapon.ammoChanged")

data class WeaponHit(
    val holder: GameObject,
    val weaponId: String,
    val target: GameObject,
    val point: Vector3f,
    val damage: Float,
) : GameplayEvent("weapon.hit")

/**
 * A bullet, or a projectile that only hits, met something: one per pellet, whether [target] can be damaged or not (a
 * shell that explodes publishes `Exploded` instead). [target] is the object hit, null for a body without one. [surface]
 * is its surface id, blank on a character.
 */
data class WeaponImpact(
    val source: GameObject?,
    val weaponId: String,
    val target: GameObject?,
    val point: Vector3f,
    val normal: Vector3f,
    val surface: String,
) : GameplayEvent("weapon.impact")

/** A flash went off: it blinds AIs and the player's screen within [radius] metres, for at most [seconds]. */
data class FlashWentOff(val source: GameObject?, val point: Vector3f, val radius: Float, val seconds: Float) :
    GameplayEvent("weapon.flash")

data class WeaponPickedUp(val holder: GameObject, val weaponId: String, val ammoItem: String, val ammo: Int) :
    GameplayEvent("weapon.pickedUp")
