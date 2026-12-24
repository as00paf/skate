package com.pafoid.skate.engine.audio

/** Set names are `destruction.<key>.break|crack`. */
enum class DestructionSoundKind(val suffix: String) {
    BREAK("break"),
    CRACK("crack"),
}

/** On the SFX bus, in 3D, at the hit or break point. */
data class DestructionAudioConfig(
    val enabled: Boolean = true,
    val breakVolume: Float = 1f,
    val crackVolume: Float = 0.6f,
    val minDistance: Float = 3f,
    val maxDistance: Float = 50f,
    val breakPriority: Int = 100,
    val crackPriority: Int = 70,
    /** Hits doing less damage than this make no crack (a skater brushing a crate). */
    val crackMinDamage: Float = 5f,
    val fullCrackDamage: Float = 50f,
    /** Break impulse (N·s) at and above which a break plays at full volume; a break from API damage (0) is full. */
    val fullBreakImpulse: Float = 600f,
    /** A prop cracks at most once per this many seconds (resting contacts, a grind along a fence). */
    val crackCooldown: Float = 0.15f,
    /** At most this many breaks start per frame (an explosion), and as many cracks; the rest are dropped. */
    val maxBreaksPerFrame: Int = 4,
    val maxCracksPerFrame: Int = 4,
    /** Clips by set name (`destruction.glass.break`), replacing the built-in placeholders; an empty list mutes it. */
    val clips: Map<String, List<String>> = emptyMap(),
) {
    /** An override for the key itself (a project's own `"ice"`) wins over the built-in set it maps to. */
    fun clips(surface: String, kind: DestructionSoundKind): List<String> {
        clips[DestructionSounds.setName(surface, kind)]?.let { return it }
        val builtIn = DestructionSounds.resolve(surface)
        return clips[DestructionSounds.setName(builtIn, kind)] ?: DestructionSounds.placeholderClips(builtIn, kind)
    }
}

object DestructionSounds {
    const val ROOT = "engine:Sounds/Destruction"

    val BUILT_IN: List<String> = listOf("wood", "glass", "stone", "metal")

    /** Matches `DestructibleComponent.surface`'s default. */
    const val DEFAULT = "wood"

    /** Other common keys, surface ids included, and the built-in set they sound like. */
    private val ALIASES: Map<String, String> = mapOf(
        "plywood" to "wood", "crate" to "wood",
        "ice" to "glass", "window" to "glass",
        "rock" to "stone", "concrete" to "stone", "park_concrete" to "stone", "asphalt" to "stone", "brick" to "stone",
        "tile" to "stone", "gravel" to "stone", "ceramic" to "stone",
        "coping" to "metal", "steel" to "metal", "iron" to "metal",
    )

    /** The built-in set [surface] plays: itself, its alias, else [DEFAULT]. Case-insensitive. */
    fun resolve(surface: String): String = find(surface) ?: DEFAULT

    /** The built-in set of [surface], null when none sounds like it. */
    fun find(surface: String): String? {
        val key = surface.trim().lowercase()
        return if (key in BUILT_IN) key else ALIASES[key]
    }

    fun setName(surface: String, kind: DestructionSoundKind): String = "destruction.$surface.${kind.suffix}"

    fun placeholderCount(kind: DestructionSoundKind): Int = when (kind) {
        DestructionSoundKind.BREAK -> 3
        DestructionSoundKind.CRACK -> 2
    }

    /** The placeholder clips of a [BUILT_IN] surface (others: [resolve] first). */
    fun placeholderClips(builtIn: String, kind: DestructionSoundKind): List<String> =
        List(placeholderCount(kind)) { i -> "$ROOT/$builtIn/${kind.suffix}_${(i + 1).toString().padStart(2, '0')}.wav" }

    /** Every placeholder file, for packing exports. */
    val ALL_PLACEHOLDERS: List<String> =
        BUILT_IN.flatMap { s -> DestructionSoundKind.entries.flatMap { k -> placeholderClips(s, k) } }

    const val MIN_BREAK_GAIN = 0.5f
    const val MIN_CRACK_GAIN = 0.4f

    /** Break loudness for [impulse] N·s: [MIN_BREAK_GAIN] for a soft one, 1 at [full]; 0 (API damage) is full. */
    fun breakGain(impulse: Float, full: Float): Float {
        if (impulse <= 0f || full <= 0f) return 1f
        return MIN_BREAK_GAIN + (1f - MIN_BREAK_GAIN) * (impulse / full).coerceIn(0f, 1f)
    }

    fun crackGain(damage: Float, full: Float): Float {
        val t = if (full <= 0f) 1f else (damage / full).coerceIn(0f, 1f)
        return MIN_CRACK_GAIN + (1f - MIN_CRACK_GAIN) * t
    }
}
