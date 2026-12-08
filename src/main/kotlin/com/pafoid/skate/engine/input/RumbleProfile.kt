package com.pafoid.skate.engine.input

import kotlinx.serialization.Serializable

const val RUMBLE_MIN_DURATION = 0.05f
const val RUMBLE_MAX_DURATION = 5f

/**
 * A named rumble effect saved with the project (INP-17), in [InputMappings.rumbleProfiles]. Games play it by id
 * through `InputSystem.playRumble`, so feel can be tuned in the editor without touching code.
 */
@Serializable
data class RumbleProfile(
    val id: String,
    /** Low-frequency (heavy) motor speed, 0..1. */
    val strong: Float = 0.8f,
    /** High-frequency (light) motor speed, 0..1. */
    val weak: Float = 0.5f,
    /** Seconds, [RUMBLE_MIN_DURATION]..[RUMBLE_MAX_DURATION]. */
    val duration: Float = 0.3f,
    val pattern: RumblePattern = RumblePattern.CONSTANT,
) {
    /** Copy with every value in range (hand-edited project files may hold anything). */
    fun clamped(): RumbleProfile = copy(
        strong = strong.coerceIn(0f, 1f),
        weak = weak.coerceIn(0f, 1f),
        duration = duration.coerceIn(RUMBLE_MIN_DURATION, RUMBLE_MAX_DURATION),
    )
}

/** Why a rumble profile id cannot be saved. */
enum class RumbleProfileProblem {
    /** The id does not match [ProjectActionSet.ID_PATTERN] (lower case, digits, `_` and `.`). */
    INVALID_ID,

    /** Another profile already uses the id. */
    DUPLICATE_ID,
}

/** The profile [id], or null. */
fun List<RumbleProfile>.profile(id: String): RumbleProfile? = firstOrNull { it.id == id }

/**
 * Why [id] cannot be used when saving over [replacing] (the profile being edited, null for a new one), or null when
 * it can. Pure; the editor shows it live.
 */
fun List<RumbleProfile>.rumbleIdProblem(id: String, replacing: String? = null): RumbleProfileProblem? = when {
    !ProjectActionSet.isValidId(id) -> RumbleProfileProblem.INVALID_ID
    id != replacing && any { it.id == id } -> RumbleProfileProblem.DUPLICATE_ID
    else -> null
}

/**
 * Copy with [profile] (clamped) saved: it takes the place of [replacing] when that exists (a rename keeps the order),
 * else of the profile with the same id, else it is appended. Check [rumbleIdProblem] first.
 */
fun List<RumbleProfile>.withProfile(profile: RumbleProfile, replacing: String? = null): List<RumbleProfile> {
    val saved = profile.clamped()
    val at = indexOfFirst { it.id == (replacing ?: saved.id) }.takeIf { it >= 0 } ?: indexOfFirst { it.id == saved.id }
    return if (at < 0) this + saved else toMutableList().also { it[at] = saved }
}

fun List<RumbleProfile>.withoutProfile(id: String): List<RumbleProfile> = filter { it.id != id }
