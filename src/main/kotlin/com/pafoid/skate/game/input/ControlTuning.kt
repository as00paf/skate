package com.pafoid.skate.game.input

import com.pafoid.skate.engine.gameplay.CharacterConfigs
import kotlinx.serialization.Serializable

/**
 * The trick and flick thresholds of each control scheme, tuned per project (GPL-35). They live in the `controls`
 * section of the skater's character config (`engine:Data/skater.character.json`; a project edits its own copy in the
 * Properties window), keyed by scheme id. A scheme missing from the section keeps its shipped values.
 */
object ControlTuning {

    /** Only the `controls` section of a character config (the rest is ignored). */
    @Serializable
    private class Section(val controls: Map<String, TrickInputSettings> = defaults())

    /** The shipped thresholds of every scheme, by id: what a new config's `controls` section holds. */
    fun defaults(): Map<String, TrickInputSettings> = ControlSchemes.all.associate { it.id to it.tricks }

    /** Every shipped scheme with its thresholds from [tuning] (kept in range), by id; unknown ids are ignored. */
    fun schemes(tuning: Map<String, TrickInputSettings>): Map<String, ControlScheme> =
        ControlSchemes.all.associate { scheme -> scheme.id to (tuning[scheme.id]?.let { scheme.copy(tricks = it.sanitized()) } ?: scheme) }

    /** The thresholds in the `controls` section of the config [text]; shipped values when it has none or is invalid. */
    fun decode(path: String, text: String?): Map<String, TrickInputSettings> =
        CharacterConfigs.decode(path, text) { Section() }.controls

    /** The tuned schemes of the config at [path] (project copy first, through the engine's reader). */
    fun load(path: String): Map<String, ControlScheme> = schemes(decode(path, CharacterConfigs.readText(path)))
}

/** These thresholds kept in their valid ranges (a hand-edited file cannot break the trick reader). */
fun TrickInputSettings.sanitized(): TrickInputSettings = copy(
    flick = flick.sanitized(),
    preload = preload.coerceIn(0f, 1f),
    popThreshold = popThreshold.coerceIn(0f, 1f),
    popWindowSec = popWindowSec.coerceAtLeast(0f),
    shoveGraceSec = shoveGraceSec.coerceAtLeast(0f),
    turningDegPerFrame = turningDegPerFrame.coerceAtLeast(0f),
    fullTurnDeg = fullTurnDeg.coerceIn(0f, 720f),
    directionThreshold = directionThreshold.coerceIn(0f, 1f),
)

/** See [TrickInputSettings.sanitized]. */
fun FlickSettings.sanitized(): FlickSettings {
    val dead = deadZone.coerceIn(0f, 1f)
    val quarter = quarterCircleDeg.coerceIn(0f, 360f)
    return copy(
        windowSec = windowSec.coerceAtLeast(MIN_WINDOW_SEC),
        endRadius = endRadius.coerceIn(dead, 1f),
        deadZone = dead,
        minTravel = minTravel.coerceAtLeast(0f),
        minSpeed = minSpeed.coerceAtLeast(0f),
        sectors = sectors.coerceIn(MIN_SECTORS, MAX_SECTORS),
        quarterCircleDeg = quarter,
        halfCircleDeg = halfCircleDeg.coerceIn(quarter, 360f),
        maxStepDeg = maxStepDeg.coerceIn(0f, 180f),
    )
}

private const val MIN_WINDOW_SEC = 0.01f
private const val MIN_SECTORS = 4
private const val MAX_SECTORS = 16
