package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.terrain.surface.SurfaceType
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes

/** The four sound sets of a surface (REN-44 §6): `surface.<id>.footstep|roll|land|slide`. */
enum class SurfaceSoundKind(val suffix: String, val looping: Boolean) {
    FOOTSTEP("footstep", false),
    ROLL("roll", true),
    LAND("land", false),
    SLIDE("slide", true),
}

/**
 * Surface sounds (AUD-19, REN-44 §6) played by `AudioSystem`: footsteps from animation `footstep` markers, landings
 * from `SurfaceLanded`, and per-body wheel roll and slide loops from `SurfaceContact`. All on the SFX bus, in 3D.
 */
data class SurfaceAudioConfig(
    val enabled: Boolean = true,
    val footstepVolume: Float = 0.6f,
    val landVolume: Float = 1f,
    val rollVolume: Float = 0.7f,
    val slideVolume: Float = 0.8f,
    /** Full volume within this distance of the sound. */
    val minDistance: Float = 2f,
    /** Silent beyond this distance. */
    val maxDistance: Float = 35f,
    val oneShotPriority: Int = 80,
    val loopPriority: Int = 90,
    /** Board speed (m/s) at which the roll loop is at full volume and top pitch. */
    val fullRollSpeed: Float = 8f,
    val minRollPitch: Float = 0.8f,
    val maxRollPitch: Float = 1.3f,
    /** Sideways speed (m/s) at which the slide loop is at full volume. */
    val fullSlideSpeed: Float = 5f,
    /** Impact speed (m/s) at and above which a landing plays at full volume. */
    val fullLandSpeed: Float = 6f,
    /** How fast a loop layer's gain moves towards its target, in gain per second (border cross-fade, take-off). */
    val fadePerSecond: Float = 6f,
    /** A body whose contact has not been reported for this many seconds fades out (it stopped publishing or left). */
    val contactTimeout: Float = 0.25f,
    /** At most this many footsteps and landings start per frame; the rest of a burst is dropped. */
    val maxOneShotsPerFrame: Int = 6,
    /** Clips by set name (`surface.sand.footstep`), replacing the built-in placeholders; an empty list mutes the set. */
    val clips: Map<String, List<String>> = emptyMap(),
) {
    /** The clips of [surface]'s [kind] set: an override from [clips], else the built-in placeholders. */
    fun clips(surface: SurfaceType, kind: SurfaceSoundKind): List<String> =
        clips[SurfaceSounds.setName(surface, kind)] ?: SurfaceSounds.placeholderClips(surface, kind)
}

object SurfaceSounds {
    const val ROOT = "engine:Sounds/Surfaces"

    /** Clips per placeholder set: a few footsteps and landings so the random-without-repeat pick has a choice. */
    fun placeholderCount(kind: SurfaceSoundKind): Int = when (kind) {
        SurfaceSoundKind.FOOTSTEP -> 3
        SurfaceSoundKind.LAND -> 2
        SurfaceSoundKind.ROLL, SurfaceSoundKind.SLIDE -> 1
    }

    /** `surface.<id>.<kind>`, from the surface's `audio` prefix. */
    fun setName(surface: SurfaceType, kind: SurfaceSoundKind): String = "${surface.audio}.${kind.suffix}"

    /**
     * The built-in clips of [surface]'s [kind] set. Water has no files of its own: footsteps and landings in water
     * are the water splashes (AUD-01 wins, REN-44 §6) and nothing rolls or slides on it.
     */
    fun placeholderClips(surface: SurfaceType, kind: SurfaceSoundKind): List<String> {
        if (surface.id == SurfaceTypes.WATER.id) {
            return if (kind.looping) emptyList() else WaterAudio.DEFAULT_SPLASHES
        }
        val n = placeholderCount(kind)
        return List(n) { i -> clipPath(surface.id, kind, i + 1) }
    }

    fun clipPath(surfaceId: String, kind: SurfaceSoundKind, index: Int): String =
        "$ROOT/$surfaceId/${kind.suffix}_${index.toString().padStart(2, '0')}.wav"

    /** Every placeholder file of the built-in surfaces, for packing exports. */
    val ALL_PLACEHOLDERS: List<String> = SurfaceTypes.ALL
        .filter { it.id != SurfaceTypes.WATER.id }
        .flatMap { s -> SurfaceSoundKind.entries.flatMap { k -> placeholderClips(s, k) } }

    /** True for animation markers that are footsteps: `footstep`, `footstep_l`, `Footstep.Right`, ... */
    fun isFootstep(markerName: String): Boolean = markerName.startsWith("footstep", ignoreCase = true)

    /** Quietest landing (a hop off a kerb). */
    const val MIN_LAND_GAIN = 0.3f

    /** Landing loudness for an impact at [speed] m/s: [MIN_LAND_GAIN] at rest, 1 at [full]. */
    fun landGain(speed: Float, full: Float): Float {
        val t = if (full <= 0f) 1f else (speed / full).coerceIn(0f, 1f)
        return MIN_LAND_GAIN + (1f - MIN_LAND_GAIN) * t
    }

    /** Loop level for a [speed] against the speed of full volume [full]: 0 at rest, 1 at and above [full]. */
    fun speedLevel(speed: Float, full: Float): Float = if (full <= 0f) 1f else (speed / full).coerceIn(0f, 1f)

    /** Roll loop pitch: [SurfaceAudioConfig.minRollPitch] at rest up to the max at full speed. */
    fun rollPitch(speed: Float, config: SurfaceAudioConfig): Float =
        config.minRollPitch + (config.maxRollPitch - config.minRollPitch) * speedLevel(speed, config.fullRollSpeed)
}

/**
 * The gains of one body's loop (roll or slide) across surfaces: one layer per surface heard, each fading towards its
 * target, so crossing a sand/rock border cross-fades the two clips instead of cutting, and leaving the ground fades
 * out. Pure: `AudioSystem` gives each audible layer a voice and releases it once the layer is [removeSilent]d.
 */
class SurfaceLoopMix {
    class Layer(val surface: SurfaceType) {
        var gain = 0f
        var target = 0f
        /** Voice key of the playing loop; 0 when it has none (no clip, no voice, or not started yet). */
        var voiceKey = 0
    }

    val layers = ArrayList<Layer>()

    /** Targets [level] split between [first] and [second] by their weights; every other surface fades out. */
    fun setTargets(first: SurfaceType, firstWeight: Float, second: SurfaceType, secondWeight: Float, level: Float) {
        for (l in layers) l.target = 0f
        val total = firstWeight + secondWeight
        val a = if (total > 0f) firstWeight / total else 1f
        layer(first).target += level * a
        if (second !== first) layer(second).target += level * (1f - a)
        else layer(first).target += level * (1f - a)
    }

    /** Fades everything out (airborne, stopped, gone). */
    fun silence() {
        for (l in layers) l.target = 0f
    }

    /** Moves each gain towards its target by at most [fadePerSecond] × [dt]. */
    fun step(dt: Float, fadePerSecond: Float) {
        val max = fadePerSecond * dt
        for (l in layers) {
            val d = l.target - l.gain
            l.gain = if (d > max) l.gain + max else if (d < -max) l.gain - max else l.target
        }
    }

    /** Removes the layers that faded out and are not wanted, calling [onRemoved] for each (to release its voice). */
    inline fun removeSilent(onRemoved: (Layer) -> Unit) {
        val it = layers.iterator()
        while (it.hasNext()) {
            val l = it.next()
            if (l.gain <= 0f && l.target <= 0f) {
                onRemoved(l)
                it.remove()
            }
        }
    }

    val isSilent: Boolean get() = layers.isEmpty()

    fun gainOf(surface: SurfaceType): Float = layers.firstOrNull { it.surface === surface }?.gain ?: 0f

    private fun layer(surface: SurfaceType): Layer =
        layers.firstOrNull { it.surface === surface } ?: Layer(surface).also { layers += it }
}
