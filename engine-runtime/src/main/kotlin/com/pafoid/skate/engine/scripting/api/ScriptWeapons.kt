package com.pafoid.skate.engine.scripting.api

/** The rounds in a weapon's magazine and the reserve ammo behind it; [reserve] is -1 for a weapon with no ammo item. */
interface ScriptWeaponAmmo {
    val magazine: Int
    val reserve: Int

    companion object {
        operator fun invoke(magazine: Int, reserve: Int): ScriptWeaponAmmo = Ammo(magazine, reserve)
    }

    private data class Ammo(override val magazine: Int, override val reserve: Int) : ScriptWeaponAmmo
}

/**
 * `ctx.weapons`: the weapons this entity carries (its WeaponHolder component), from the game's weapon library.
 * Nothing here throws: an unknown weapon, or an entity without a holder, just returns false (and is logged).
 */
interface ScriptWeapons {
    /** The id of the weapon in hand; empty when none. */
    val active: String

    /** The ids of the carried weapons, in slot order. */
    val owned: List<String>

    fun has(weapon: String): Boolean

    /** Adds [weapon] and [ammo] rounds of its ammo item to the inventory; false when nothing was given. */
    fun give(weapon: String, ammo: Int = 0): Boolean

    /** Shoots on the next update as a trigger press; [hold] keeps it held (automatic weapons) until [releaseFire]. */
    fun fire(hold: Boolean = false)

    fun releaseFire()

    fun reload()

    /** Sets off, on the next update, every remote charge (C4) this entity has out, whatever weapon is in hand. */
    fun detonate()

    /** Takes [weapon] in hand; false, with no change, when it is not carried. */
    fun switchTo(weapon: String): Boolean

    /** The ammo of [weapon], or of the one in hand when empty. */
    fun ammo(weapon: String = ""): ScriptWeaponAmmo

    /** Calls [handler] with the weapon id of each shot this entity fires, before a script update. Removed with it. */
    fun onFired(handler: (weapon: String) -> Unit)

    /** Calls [handler] with the weapon, target and damage of each hit this entity lands, before a script update. */
    fun onHit(handler: (weapon: String, target: ScriptEntity, damage: Float) -> Unit)
}

/** No weapons (tests, tools): nothing is carried and nothing can be given. */
object NoScriptWeapons : ScriptWeapons {
    override val active: String = ""
    override val owned: List<String> = emptyList()
    override fun has(weapon: String) = false
    override fun give(weapon: String, ammo: Int) = false
    override fun fire(hold: Boolean) = Unit
    override fun releaseFire() = Unit
    override fun reload() = Unit
    override fun detonate() = Unit
    override fun switchTo(weapon: String) = false
    override fun ammo(weapon: String) = ScriptWeaponAmmo(0, 0)
    override fun onFired(handler: (weapon: String) -> Unit) = Unit
    override fun onHit(handler: (weapon: String, target: ScriptEntity, damage: Float) -> Unit) = Unit
}
