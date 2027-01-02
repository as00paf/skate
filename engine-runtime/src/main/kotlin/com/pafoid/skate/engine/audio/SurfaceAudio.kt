package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.gameplay.gait.StrideLength
import com.pafoid.skate.engine.terrain.surface.SurfaceType
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes

/**
 * Set names are `surface.<id>.footstep|roll|land|slide|grind|tyre|skid`. A surface without a grind set grinds with its
 * slide set ([SurfaceAudioConfig.clips]); a surface without a tyre or skid set is silent for that kind ([TyreSounds]).
 */
enum class SurfaceSoundKind(val suffix: String, val looping: Boolean) {
    FOOTSTEP("footstep", false),
    ROLL("roll", true),
    LAND("land", false),
    SLIDE("slide", true),

    /** A skateboard's trucks or deck along a rail, ledge or coping. */
    GRIND("grind", true),

    /** A vehicle's tyres rolling: one loop per vehicle ([TyreAudio]). */
    TYRE("tyre", true),

    /** A vehicle's tyres slipping (wheelspin, locked brakes, a slide): one loop per vehicle ([TyreAudio]). */
    SKID("skid", true),
}

/** All on the SFX bus, in 3D. */
data class SurfaceAudioConfig(
    val enabled: Boolean = true,
    val footstepVolume: Float = 0.6f,
    val landVolume: Float = 1f,
    val rollVolume: Float = 0.7f,
    val slideVolume: Float = 0.8f,
    val minDistance: Float = 2f,
    val maxDistance: Float = 35f,
    val oneShotPriority: Int = 80,
    val loopPriority: Int = 90,
    /** Board speed (m/s) at which the roll loop is at full volume and top pitch. */
    val fullRollSpeed: Float = 8f,
    val minRollPitch: Float = 0.8f,
    val maxRollPitch: Float = 1.3f,
    /** Sideways speed (m/s) at which the slide loop is at full volume. */
    val fullSlideSpeed: Float = 5f,
    val grindVolume: Float = 0.9f,
    /** Grind speed (m/s) at which the grind loop is at full volume and top pitch. */
    val fullGrindSpeed: Float = 6f,
    val minGrindPitch: Float = 0.85f,
    val maxGrindPitch: Float = 1.2f,
    val tyreVolume: Float = 0.8f,
    /** Mean wheel speed (m/s) at which the tyre loop is at full volume and top pitch. */
    val fullTyreSpeed: Float = 25f,
    val minTyrePitch: Float = 0.75f,
    val maxTyrePitch: Float = 1.4f,
    val skidVolume: Float = 0.9f,
    /** Slip angle (degrees) up to which a vehicle's tyres grip silently in a turn. */
    val minSkidAngle: Float = 8f,
    /** Slip angle (degrees) at which the skid loop is at full volume. */
    val fullSkidAngle: Float = 20f,
    /** Share of its rolling speed a braked wheel may lack without skidding; 1 is a locked wheel. */
    val minLockSlip: Float = 0.3f,
    val fullLockSlip: Float = 0.8f,
    /** Wheelspin (m/s of wheel surface speed over the ground) up to which a launch does not skid. */
    val minSpinSlip: Float = 9f,
    val fullSpinSlip: Float = 18f,
    /** Vehicle tyres and skids are heard to this distance, further than footsteps. */
    val vehicleMaxDistance: Float = 60f,
    /** Impact speed (m/s) at and above which a landing plays at full volume. */
    val fullLandSpeed: Float = 6f,
    /**
     * Characters (a `GroundStateComponent` and a body, not mounted, not swimming) step and land on their own
     * ([FootstepCadence]); false leaves only animation markers.
     */
    val characterFootsteps: Boolean = true,
    /** Seconds after a `footstep` marker during which the character makes no steps of its own. */
    val footstepMarkerTimeout: Float = 1f,
    /**
     * Metres between the steps of a character whose legs are not seen to walk (a first-person body, one off screen), at
     * a crawl and at [fullFootstepSpeed]: about 1 m at a walk and 2 m at a run, as in the fitted walk and run clips.
     */
    val minStrideLength: Float = StrideLength.CRAWL,
    val maxStrideLength: Float = StrideLength.RUN,
    /** Character speed (m/s) at which footsteps are loudest and the stride longest. */
    val fullFootstepSpeed: Float = StrideLength.RUN_SPEED,
    /** Below this speed (m/s) a standing character makes no steps of its own. */
    val minFootstepSpeed: Float = 0.5f,
    /** Footstep gain at a crawl; 1 at [fullFootstepSpeed]. */
    val minFootstepGain: Float = 0.4f,
    /** A character touching down slower than this (m/s, a step off a kerb) plays no landing. */
    val minLandSpeed: Float = 2.5f,
    /** How fast a loop layer's gain moves towards its target, in gain per second (border cross-fade, take-off). */
    val fadePerSecond: Float = 6f,
    /** A body whose contact has not been reported for this many seconds fades out (it stopped publishing or left). */
    val contactTimeout: Float = 0.25f,
    /** At most this many footsteps and landings start per frame; the rest of a burst is dropped. */
    val maxOneShotsPerFrame: Int = 6,
    /** Clips by set name (`surface.sand.footstep`), replacing the built-in placeholders; an empty list mutes the set. */
    val clips: Map<String, List<String>> = emptyMap(),
) {
    /**
     * These [clips], then the surface's own [SurfaceType.sounds], then the engine's. A grind falls back to the slide
     * when none of them has a grind set for the surface.
     */
    fun clips(surface: SurfaceType, kind: SurfaceSoundKind): List<String> {
        val own = clips[SurfaceSounds.setName(surface, kind)] ?: surface.sounds[kind.suffix]
        return when {
            own != null -> own
            kind == SurfaceSoundKind.GRIND && !SurfaceSounds.hasGrindPlaceholder(surface) ->
                clips(surface, SurfaceSoundKind.SLIDE)
            else -> SurfaceSounds.placeholderClips(surface, kind)
        }
    }
}

private val ENGINE_SETS: Set<String> = (SurfaceTypes.BUILT_IN + OverlaySurfaces.ALL).map { it.id }.toSet()

/** The built-in or overlay surface whose files [surface] plays; null when its [SurfaceType.audio] names none. */
private fun engineSet(surface: SurfaceType): String? =
    surface.audio.removePrefix("surface.").takeIf { it in ENGINE_SETS }

object SurfaceSounds {
    const val ROOT = "engine:Sounds/Surfaces"

    /** Clips per placeholder set: a few footsteps and landings so the random-without-repeat pick has a choice. */
    fun placeholderCount(kind: SurfaceSoundKind): Int = when (kind) {
        SurfaceSoundKind.FOOTSTEP -> 3
        SurfaceSoundKind.LAND -> 2
        SurfaceSoundKind.ROLL, SurfaceSoundKind.SLIDE, SurfaceSoundKind.GRIND,
        SurfaceSoundKind.TYRE, SurfaceSoundKind.SKID -> 1
    }

    /** The built-ins with a grind file of their own; every other surface grinds with its slide. */
    val GRIND_PLACEHOLDERS: Set<String> = setOf(SurfaceTypes.COPING.id, SurfaceTypes.METAL.id)

    fun hasGrindPlaceholder(surface: SurfaceType): Boolean = engineSet(surface) in GRIND_PLACEHOLDERS

    fun setName(surface: SurfaceType, kind: SurfaceSoundKind): String = "${surface.audio}.${kind.suffix}"

    /**
     * Footsteps and landings in water are the water splashes, and nothing rolls, slides or grinds on it; its only files
     * are the tyre spray and skid. Only [GRIND_PLACEHOLDERS] have grind files, and only [TyreSounds.PLACEHOLDERS] tyre
     * and skid files: the rest have no placeholder for those kinds.
     */
    fun placeholderClips(surface: SurfaceType, kind: SurfaceSoundKind): List<String> {
        val set = engineSet(surface) ?: return emptyList()
        return when {
            TyreSounds.isTyreKind(kind) && set !in TyreSounds.PLACEHOLDERS -> emptyList()
            TyreSounds.isTyreKind(kind) -> List(placeholderCount(kind)) { i -> clipPath(set, kind, i + 1) }
            set == SurfaceTypes.WATER.id -> if (kind.looping) emptyList() else WaterAudio.DEFAULT_SPLASHES
            kind == SurfaceSoundKind.GRIND && !hasGrindPlaceholder(surface) -> emptyList()
            else -> List(placeholderCount(kind)) { i -> clipPath(set, kind, i + 1) }
        }
    }

    fun clipPath(surfaceId: String, kind: SurfaceSoundKind, index: Int): String =
        "$ROOT/$surfaceId/${kind.suffix}_${index.toString().padStart(2, '0')}.wav"

    /** Every placeholder file of the built-in and overlay surfaces, for packing exports (not the water splashes). */
    val ALL_PLACEHOLDERS: List<String> = (SurfaceTypes.BUILT_IN + OverlaySurfaces.ALL)
        .flatMap { s -> SurfaceSoundKind.entries.flatMap { k -> placeholderClips(s, k) } }
        .filter { it.startsWith("$ROOT/") }

    /** True for animation markers that are footsteps: `footstep`, `footstep_l`, `Footstep.Right`, ... */
    fun isFootstep(markerName: String): Boolean = markerName.startsWith("footstep", ignoreCase = true)

    const val MIN_LAND_GAIN = 0.3f

    /** Landing loudness for an impact at [speed] m/s: [MIN_LAND_GAIN] at rest, 1 at [full]. */
    fun landGain(speed: Float, full: Float): Float {
        val t = if (full <= 0f) 1f else (speed / full).coerceIn(0f, 1f)
        return MIN_LAND_GAIN + (1f - MIN_LAND_GAIN) * t
    }

    fun speedLevel(speed: Float, full: Float): Float = if (full <= 0f) 1f else (speed / full).coerceIn(0f, 1f)

    fun rollPitch(speed: Float, config: SurfaceAudioConfig): Float =
        config.minRollPitch + (config.maxRollPitch - config.minRollPitch) * speedLevel(speed, config.fullRollSpeed)

    fun grindPitch(speed: Float, config: SurfaceAudioConfig): Float =
        config.minGrindPitch + (config.maxGrindPitch - config.minGrindPitch) * speedLevel(speed, config.fullGrindSpeed)
}

/**
 * The gains of one body's loop (roll, slide or grind) across surfaces: one layer per surface heard, each fading
 * towards its target, so crossing a sand/rock border cross-fades the two clips instead of cutting, and leaving the
 * ground fades out. Pure: `AudioSystem` gives each audible layer a voice and releases it once the layer is
 * [removeSilent]d.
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

    /** Moves [weight] (0..1) of every layer's target to [surface]: a replace zone, cross-faded at its rim. */
    fun replaceTargets(surface: SurfaceType, weight: Float) {
        if (weight <= 0f) return
        var moved = 0f
        for (l in layers) {
            val m = l.target * weight
            l.target -= m
            moved += m
        }
        layer(surface).target += moved
    }

    /** Adds [level] to [surface]'s target, on top of the others: a layer zone. */
    fun addTarget(surface: SurfaceType, level: Float) {
        if (level > 0f) layer(surface).target += level
    }

    fun silence() {
        for (l in layers) l.target = 0f
    }

    fun step(dt: Float, fadePerSecond: Float) {
        val max = fadePerSecond * dt
        for (l in layers) {
            val d = l.target - l.gain
            l.gain = if (d > max) l.gain + max else if (d < -max) l.gain - max else l.target
        }
    }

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

    private fun layer(surface: SurfaceType): Layer =
        layers.firstOrNull { it.surface === surface } ?: Layer(surface).also { layers += it }
}
