package com.pafoid.skate.engine.gameplay.skate.input
import com.pafoid.skate.engine.gameplay.CharacterConfigs
import kotlinx.serialization.Serializable

/** Kept in the skater config's `controls` section by scheme id; a scheme missing from it keeps its shipped values. */
object ControlTuning {

    @Serializable
    private class Section(val controls: Map<String, TrickInputSettings> = defaults())

    fun defaults(): Map<String, TrickInputSettings> = ControlSchemes.all.associate { it.id to it.tricks }

    /** Kept in range; unknown ids are ignored. */
    fun schemes(tuning: Map<String, TrickInputSettings>): Map<String, ControlScheme> =
        ControlSchemes.all.associate { scheme -> scheme.id to (tuning[scheme.id]?.let { scheme.copy(tricks = it.sanitized()) } ?: scheme) }

    /** Shipped values when it has none or is invalid. */
    fun decode(path: String, text: String?): Map<String, TrickInputSettings> =
        CharacterConfigs.decode(path, text) { Section() }.controls

    /** The project copy first, through the engine's reader. */
    fun load(path: String): Map<String, ControlScheme> = schemes(decode(path, CharacterConfigs.readText(path)))
}

/** A hand-edited file cannot break the trick reader. */
fun TrickInputSettings.sanitized(): TrickInputSettings = copy(
    flick = flick.sanitized(),
    preload = preload.coerceIn(0f, 1f),
    popThreshold = popThreshold.coerceIn(0f, 1f),
    popWindowSec = popWindowSec.coerceAtLeast(0f),
    shoveGraceSec = shoveGraceSec.coerceAtLeast(0f),
    turningDegPerFrame = turningDegPerFrame.coerceAtLeast(0f),
    fullTurnDeg = fullTurnDeg.coerceIn(0f, 720f),
    directionThreshold = directionThreshold.coerceIn(0f, 1f),
    manualMin = manualMin.coerceIn(0f, 1f),
    manualHoldSec = manualHoldSec.coerceAtLeast(0f),
    ollieChargeSec = ollieChargeSec.coerceAtLeast(0f),
    ollieMinPop = ollieMinPop.coerceIn(0f, 1f),
    sideRadius = sideRadius.coerceIn(0f, 1f),
    popSlowSpeed = popSlowSpeed.coerceAtLeast(0f),
    popFullSpeed = popFullSpeed.coerceAtLeast(popSlowSpeed.coerceAtLeast(0f) + MIN_SPEED_RANGE),
)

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
private const val MIN_SPEED_RANGE = 0.1f
private const val MIN_SECTORS = 4
private const val MAX_SECTORS = 16
