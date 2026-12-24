package com.pafoid.skate.engine.gameplay.weapons

import kotlinx.serialization.Serializable

/** What a projectile does at the first thing it meets. */
enum class ProjectileContact {
    /** Hits it and goes off. */
    DETONATE,

    /** Bounces and rolls until its fuse or its thrower sets it off. */
    BOUNCE,

    /** Stays on it, and follows it when it moves, until its fuse or its thrower sets it off. */
    STICK,
}

/** A blinding flash; no flash without a [radius]. */
@Serializable
data class FlashDefinition(
    /** Metres; full strength in the nearer half, fading to none at the edge. */
    val radius: Float = 0f,
    /** Seconds the strongest flash blinds for. */
    val seconds: Float = 4f,
)

/** What is left where a projectile went off: a fire, a smoke cloud, a gas. Nothing without a [radius]. */
@Serializable
data class AreaDefinition(
    /** Metres. */
    val radius: Float = 0f,
    /** Seconds it lasts; 0 = for good. */
    val seconds: Float = 8f,
    /** Seconds to reach its full radius. */
    val growSeconds: Float = 0f,
    val damagePerSecond: Float = 0f,
    val damageType: String = "fire",
    /** AIs do not see through it. */
    val blocksSight: Boolean = false,
    /** Its look; empty: built-in flames, or smoke when it blocks sight. */
    val prefab: String = "",
)

/**
 * [prefab] is optional: without it the projectile is an invisible point. Its +Z faces the flight, or its +Y points off
 * the surface it stuck to. When it goes off it does all it has of a blast ([splashRadius]), a [flash] and an [area].
 */
@Serializable
data class ProjectileDefinition(
    val prefab: String = "",
    /** Metres per second. */
    val speed: Float = 40f,
    val gravityScale: Float = 0f,
    /** Seconds before it is gone without going off; a fuse, or having stuck with [remote], overrides it. */
    val lifetime: Float = 5f,
    /** Metres; 0 = the direct hit only. */
    val splashRadius: Float = 0f,
    /** Damage at the blast centre, falling off linearly to the radius; 0 = the weapon's damage. */
    val splashDamage: Float = 0f,
    /** Push (N·s) at the blast centre, falling off linearly to the radius. */
    val splashImpulse: Float = 0f,
    /** Prefab the blast shows, its +Y off the surface, played once; empty: the built-in fireball. */
    val blastPrefab: String = "",
    val contact: ProjectileContact = ProjectileContact.DETONATE,
    /** Share of the speed kept off a surface by a [ProjectileContact.BOUNCE]. */
    val bounciness: Float = 0.35f,
    /** Seconds from the launch until it goes off, wherever it is; 0 = no fuse. */
    val fuseSeconds: Float = 0f,
    /** Goes off when its thrower presses the aim action with the weapon in hand. */
    val remote: Boolean = false,
    /** Degrees above the aim it leaves at: the arc of a throw. */
    val liftDeg: Float = 0f,
    val flash: FlashDefinition = FlashDefinition(),
    val area: AreaDefinition = AreaDefinition(),
) {
    /** Whether something happens where it ends, besides the direct hit. */
    val goesOff: Boolean get() = splashRadius > 0f || flash.radius > 0f || area.radius > 0f

    /** With the damage of its blast and its area multiplied by [factor]. */
    internal fun scaledBy(factor: Float): ProjectileDefinition = if (factor == 1f) {
        this
    } else {
        copy(splashDamage = splashDamage * factor, area = area.copy(damagePerSecond = area.damagePerSecond * factor))
    }

    internal fun problems(): List<String> = buildList {
        if (contact != ProjectileContact.DETONATE && fuseSeconds <= 0f && !remote) {
            add("needs a fuse or a remote: its projectile never goes off")
        }
        if (bounciness !in 0f..1f) add("needs a bounciness from 0 to 1")
        val lengths = listOf(
            fuseSeconds, splashRadius, flash.radius, flash.seconds, area.radius, area.seconds, area.growSeconds,
            area.damagePerSecond,
        )
        if (lengths.any { !it.isFinite() || it < 0f }) add("has a negative projectile value")
    }
}
