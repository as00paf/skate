package com.pafoid.skate.engine.gameplay.weapons

import com.pafoid.skate.engine.assets.serialization.engineJson
import com.pafoid.skate.engine.gameplay.combat.DamageTypes
import kotlinx.serialization.Serializable

enum class WeaponKind { HITSCAN, PROJECTILE }

enum class FireMode {
    /** One shot per trigger press. */
    SEMI,

    /** Shots while the trigger is held. */
    AUTO,

    /** A press fires [WeaponDefinition.burstCount] shots, whatever the trigger does after. */
    BURST,
}

enum class ReloadMode {
    /** The whole magazine is refilled when the reload ends. */
    MAGAZINE,

    /** One round per [WeaponDefinition.reloadSeconds]; firing interrupts it. */
    PER_ROUND,
}

@Serializable
data class WeaponDefinition(
    val id: String,
    val nameKey: String = "",
    val weaponClass: WeaponClass = WeaponClass.PISTOL,
    val kind: WeaponKind = WeaponKind.HITSCAN,
    val damage: Float = 10f,
    val damageType: String = DamageTypes.PHYSICAL,
    val fireMode: FireMode = FireMode.SEMI,
    val burstCount: Int = 3,
    val roundsPerMinute: Float = 600f,
    /** Rays or projectiles per shot (a shotgun). */
    val pellets: Int = 1,
    /** Half-angle of the cone each pellet is jittered in. */
    val spreadDeg: Float = 0f,
    val range: Float = 100f,
    /** Metres where damage starts to fall off; with [falloffEnd] at or below it there is no falloff. */
    val falloffStart: Float = 0f,
    val falloffEnd: Float = 0f,
    /** Share of [damage] kept at and beyond [falloffEnd]. */
    val falloffMinScale: Float = 0.25f,
    val magazineSize: Int = 12,
    /** An item id from the item database; the reserve is that item in the holder's inventory. */
    val ammoType: String = "",
    val reloadSeconds: Float = 1.5f,
    val reloadMode: ReloadMode = ReloadMode.MAGAZINE,
    val autoReload: Boolean = true,
    /** Seconds before it can fire after being brought out. */
    val drawSeconds: Float = 0.3f,
    val projectile: ProjectileDefinition = ProjectileDefinition(),
    /** Metres AIs hear a shot from; negative = the ranged default. */
    val loudness: Float = -1f,
    /** Degrees a shot pushes the first-person view up; the camera brings it back. */
    val recoil: Float = 0f,
    val aim: AimDefinition = AimDefinition(),
    /** Metres in front of the eye where projectiles appear. */
    val muzzleOffset: Float = 0.5f,
    /** Prefab left on the ground when its holder dies; empty: the pickup is invisible. */
    val dropPrefab: String = "",
    /**
     * Sound files by `shot`, `dryFire`, `reload`, `reloadEnd`, `impact`, `impact.<surface id>` and `explosion`. A
     * missing or blank one plays the built-in sound; `none` plays nothing.
     */
    val sounds: Map<String, String> = emptyMap(),
    val effects: Map<String, String> = emptyMap(),
) {
    /** Its projectiles wait for their thrower's signal, given with the aim action. */
    val isRemote: Boolean get() = kind == WeaponKind.PROJECTILE && projectile.remote

    val shotInterval: Float get() = 60f / roundsPerMinute.coerceAtLeast(MIN_RPM)

    /** Half-angle of the cone with the weapon [raised] 0 (hip) to 1 (aimed). */
    fun spreadAt(raised: Float): Float = spreadDeg * (1f + (aim.spreadScale - 1f) * raised)

    fun damageAt(distance: Float): Float {
        if (falloffEnd <= falloffStart || distance <= falloffStart) return damage
        val t = ((distance - falloffStart) / (falloffEnd - falloffStart)).coerceIn(0f, 1f)
        return damage * (1f - t * (1f - falloffMinScale.coerceIn(0f, 1f)))
    }

    private companion object {
        const val MIN_RPM = 1f
    }
}

/** The `.weapons` asset: one per game. */
@Serializable
data class WeaponSet(val weapons: List<WeaponDefinition> = emptyList()) {
    /** [ammoKnown] answers whether an item id exists; null skips that check. */
    fun validate(ammoKnown: ((String) -> Boolean)? = null): List<String> {
        val problems = mutableListOf<String>()
        val seen = HashSet<String>()
        for (w in weapons) {
            if (w.id.isBlank()) {
                problems += "A weapon has a blank id"
                continue
            }
            if (!seen.add(w.id)) problems += "Weapon '${w.id}' is defined twice"
            problems += notPositive(w).map { "Weapon '${w.id}' needs a positive $it" }
            if (w.pellets <= 0) problems += "Weapon '${w.id}' needs at least one pellet"
            if (w.fireMode == FireMode.BURST && w.burstCount <= 0) {
                problems += "Weapon '${w.id}' needs a positive burstCount"
            }
            if (w.kind == WeaponKind.PROJECTILE) {
                problems += w.projectile.problems().map { "Weapon '${w.id}' $it" }
            }
            if (ammoKnown != null && w.ammoType.isNotBlank() && !ammoKnown(w.ammoType)) {
                problems += "Weapon '${w.id}' uses unknown ammo item '${w.ammoType}'"
            }
        }
        return problems
    }

    private fun notPositive(w: WeaponDefinition): Set<String> = mapOf(
        "roundsPerMinute" to w.roundsPerMinute,
        "magazineSize" to w.magazineSize.toFloat(),
        "damage" to w.damage,
        "aim zoom" to w.aim.zoom,
    ).filterValues { it <= 0f }.keys

    fun encode(): String = engineJson.encodeToString(serializer(), this)

    companion object {
        const val EXTENSION = "weapons"

        fun decode(text: String): WeaponSet = engineJson.decodeFromString(serializer(), text)
    }
}
