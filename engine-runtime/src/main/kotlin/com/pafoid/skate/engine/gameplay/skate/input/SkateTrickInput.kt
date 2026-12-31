package com.pafoid.skate.engine.gameplay.skate.input
import com.pafoid.skate.engine.gameplay.ActionQuery
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.skate.player.ManualType
import com.pafoid.skate.engine.gameplay.skate.player.TrickType
import com.pafoid.skate.engine.input.InputHistory
import kotlinx.serialization.Serializable
import org.joml.Vector2f
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sign

@Serializable
data class TrickInputSettings(
    val flick: FlickSettings = FlickSettings(),
    /** Flick-it: how far back (y, 0..1) the stick must have been pulled for a flick to count. */
    val preload: Float = 0.6f,
    /** Feet: y 0..1. */
    val popThreshold: Float = 0.8f,
    /** Feet: the front foot's flick picks the trick within this. */
    val popWindowSec: Float = 0.3f,
    /** Waits this long after the stick stops turning to see whether a half circle becomes a 360. */
    val shoveGraceSec: Float = 0.1f,
    /** Degrees per frame. */
    val turningDegPerFrame: Float = 3f,
    val fullTurnDeg: Float = 270f,
    /** Buttons: stick deflection that picks a flip direction. */
    val directionThreshold: Float = 0.5f,
    /** Flick-it: a trick stick held between this and [preload] (y, 0..1) manuals; forward, a nose manual. */
    val manualMin: Float = 0.25f,
    /** Flick-it: how long the stick must stay in the manual band, so a fast pull to the preload does not manual. */
    val manualHoldSec: Float = 0.12f,
    /** Holding the ollie button this long before the release pops at full height. */
    val ollieChargeSec: Float = 0.35f,
    /** Share of the full pop for a tap of the ollie button or a slow flick. */
    val ollieMinPop: Float = 0.75f,
    /** Flick-it: a stick this far from the centre (0..1) at a side turned along the rim, which is a shove-it. */
    val sideRadius: Float = 0.75f,
    /** Flick-it: a flick this slow, in stick units per second, pops at [ollieMinPop]. */
    val popSlowSpeed: Float = 3.5f,
    /** Flick-it: a flick this fast, in stick units per second, pops at full height. */
    val popFullSpeed: Float = 10f,
)

/**
 * One per rider: it keeps a short [InputHistory] of the sticks. A trick fires once; the sticks must come back to the
 * centre before the next one.
 */
class SkateTrickInput {

    /**
     * @param trick pops when grounded
     * @param airTrick only turns an ollie in the air into a flip; on the ground it does nothing
     * @param ollie the ollie button was released this frame
     * @param popStrength share (0..1) of the full pop for [trick] or [ollie]
     * @param crouch how far (0..1) the trick stick is pulled back to pop
     */
    data class Frame(
        val trick: TrickType? = null,
        val airTrick: TrickType? = null,
        val ollie: Boolean = false,
        val popStrength: Float = 1f,
        val manual: ManualType? = null,
        val crouch: Float = 0f,
    )

    private val history = InputHistory(capacity = 64)
    private val recognizer = FlickRecognizer()
    private val flickIt = FlickItReader()
    private val trickStick = Vector2f()
    private val frontStick = Vector2f()
    private var time = 0f
    private var latched = false
    private var shoveUntil = -1f
    private var popTime = Float.NEGATIVE_INFINITY
    private var backWasDown = false
    private var lastAngle = Float.NaN
    private var turning = false
    private var ollieSince = Float.NaN
    private var manualSide = 0f
    private var manualBandSince = Float.NaN

    init {
        history.track(TRICK, { trickStick.x }, { trickStick.y })
    }

    /**
     * [move] is the ride's steer (x) and lean (y), which picks a button flip's direction. The flip and ollie actions
     * are read every frame, whatever the scheme: the reader tracks press edges from the first query on.
     * [goofy] swaps left and right on the trick stick where the scheme says so ([ControlScheme.mirrorGoofy]).
     */
    fun update(
        actions: ActionQuery, move: Vector2f, scheme: ControlScheme, dt: Float, goofy: Boolean = false,
    ): Frame {
        val s = scheme.tricks
        recognizer.settings = s.flick
        time += dt.coerceAtLeast(0f)
        val side = if (goofy && scheme.mirrorGoofy) -1f else 1f
        trickStick.set(side * actions.value(SkateActions.TRICK_X), actions.value(SkateActions.TRICK_Y))
        frontStick.set(actions.value(SkateActions.FRONT_X), actions.value(SkateActions.FRONT_Y))
        history.sample(time)
        trackTurning(s)
        val flipPressed = actions.wasPressed(SkateActions.FLIP)
        val ollie = ollieButton(actions, s)
        val trick = when (scheme.style) {
            TrickStyle.FLICK_IT -> flickIt(s)
            TrickStyle.FEET -> feet(s)
            TrickStyle.BUTTONS -> null
        }
        val onStick = scheme.style == TrickStyle.FLICK_IT
        val manual = if (onStick) halfStickManual(s) else null
        val popStrength = if (trick != null) flickPop(scheme) else ollie ?: 1f
        val airTrick = if (flipPressed) buttonFlip(move, s) else null
        return Frame(trick, airTrick, ollie != null, popStrength, manual, if (onStick) crouch(s) else 0f)
    }

    /** The pop's strength on the frame the ollie button is released, else null. */
    private fun ollieButton(actions: ActionQuery, s: TrickInputSettings): Float? {
        val pressed = actions.wasPressed(SkateActions.OLLIE)
        val down = actions.isDown(SkateActions.OLLIE)
        if (pressed) ollieSince = time
        if (down || ollieSince.isNaN()) return null
        val charge = if (s.ollieChargeSec > 0f) ((time - ollieSince) / s.ollieChargeSec).coerceIn(0f, 1f) else 1f
        ollieSince = Float.NaN
        return s.ollieMinPop + (1f - s.ollieMinPop) * charge
    }

    /**
     * Flick-it's lean: the half pulled trick stick picks 5-0 or nosegrind; [balancing] a manual, moving it inside the
     * half band leans. 0 outside the band and in the other schemes.
     */
    fun stickLean(scheme: ControlScheme, balancing: Boolean): Float {
        val s = scheme.tricks
        val y = trickStick.y
        val halfWidth = (s.preload - s.manualMin) / 2f
        if (scheme.style != TrickStyle.FLICK_IT || abs(y) < s.manualMin || abs(y) >= s.preload) return 0f
        return if (balancing) (y - sign(y) * (s.manualMin + halfWidth)) / halfWidth else sign(y)
    }

    private fun crouch(s: TrickInputSettings): Float {
        if (latched || trickStick.y > -s.preload) return 0f
        val depth = s.flick.endRadius - s.preload
        return if (depth > 0f) ((-trickStick.y - s.preload) / depth).coerceIn(0f, 1f) else 1f
    }

    /** From the stick's speed over the last [POP_SPEED_SEC]; Feet always pops at full height. */
    private fun flickPop(scheme: ControlScheme): Float {
        if (scheme.style != TrickStyle.FLICK_IT) return 1f
        val s = scheme.tricks
        var travel = 0f
        var from = Float.NaN
        var lastX = 0f
        var lastY = 0f
        history.forEachSample(TRICK, POP_SPEED_SEC) { t, x, y ->
            if (from.isNaN()) from = t else travel += Vector2f.distance(lastX, lastY, x, y)
            lastX = x
            lastY = y
        }
        val seconds = time - from
        val speed = if (seconds > 0f) travel / seconds else s.popFullSpeed
        return MotionMath.lerpClamped(speed, s.popSlowSpeed, s.popFullSpeed, s.ollieMinPop, 1f)
    }

    /** Held in the half band for [TrickInputSettings.manualHoldSec], then kept while the stick stays on that side. */
    private fun halfStickManual(s: TrickInputSettings): ManualType? {
        val y = trickStick.y
        if (manualSide != 0f) {
            if (y * manualSide >= s.manualMin) return manualTypeOf(manualSide)
            manualSide = 0f
        }
        val inBand = abs(y) >= s.manualMin && abs(y) < s.preload && abs(trickStick.x) < s.manualMin
        if (!inBand) {
            manualBandSince = Float.NaN
            return null
        }
        if (manualBandSince.isNaN()) manualBandSince = time
        if (time - manualBandSince < s.manualHoldSec) return null
        manualSide = if (y < 0f) -1f else 1f
        return manualTypeOf(manualSide)
    }

    private fun manualTypeOf(side: Float) = if (side > 0f) ManualType.NOSE_MANUAL else ManualType.MANUAL

    private fun flickIt(s: TrickInputSettings): TrickType? {
        if (rearm(s, trickStick)) return null
        return flickIt.read(trickStick, time, s)?.let(::fire)
    }

    private fun feet(s: TrickInputSettings): TrickType? {
        val backDown = trickStick.y <= -s.popThreshold
        if (backDown && !backWasDown) popTime = time
        backWasDown = backDown
        if (rearm(s, trickStick, frontStick)) return null
        pendingShove(s)?.let { return fire(it) }
        if (shoveUntil >= 0f) return null
        recognizer.recognize(history, TRICK)?.takeIf { it.shape == FlickShape.HALF_CIRCLE }?.let { return shove(it, s) }
        if (time - popTime <= s.popWindowSec && frontStick.length() >= s.flick.endRadius) {
            return upFlick(recognizer.sector(frontStick.x, frontStick.y))?.let(::fire)
        }
        return null
    }

    private fun buttonFlip(move: Vector2f, s: TrickInputSettings): TrickType = when {
        move.x < -s.directionThreshold -> TrickType.KICKFLIP
        move.x > s.directionThreshold -> TrickType.HEELFLIP
        move.y < -s.directionThreshold -> TrickType.SHOVE_IT
        move.y > s.directionThreshold -> TrickType.THREE_SIXTY_SHOVE_IT
        else -> TrickType.KICKFLIP
    }

    /** By end sector (0 up, 7 up-left, 1 up-right); other directions are no trick. */
    private fun upFlick(sector: Int): TrickType? = when (sector) {
        0 -> TrickType.OLLIE
        7 -> TrickType.KICKFLIP
        1 -> TrickType.HEELFLIP
        else -> null
    }

    /** A 360 at once when it already turned that far, otherwise wait briefly for more. */
    private fun shove(flick: Flick, s: TrickInputSettings): TrickType? {
        if (abs(flick.sweepDeg) >= s.fullTurnDeg) return fire(TrickType.THREE_SIXTY_SHOVE_IT)
        shoveUntil = time + s.shoveGraceSec
        return null
    }

    /** A shove-it once the stick stopped turning for [TrickInputSettings.shoveGraceSec] or was let go. */
    private fun pendingShove(s: TrickInputSettings): TrickType? {
        if (shoveUntil < 0f) return null
        if (turning) shoveUntil = time + s.shoveGraceSec
        val flick = recognizer.recognize(history, TRICK)
        return when {
            flick != null && abs(flick.sweepDeg) >= s.fullTurnDeg -> TrickType.THREE_SIXTY_SHOVE_IT
            time >= shoveUntil || trickStick.length() < s.flick.deadZone -> TrickType.SHOVE_IT
            else -> null
        }
    }

    private fun trackTurning(s: TrickInputSettings) {
        if (trickStick.length() < s.flick.deadZone) {
            lastAngle = Float.NaN
            turning = false
            return
        }
        val angle = atan2(trickStick.y, trickStick.x)
        turning = !lastAngle.isNaN() && abs(Math.toDegrees(MotionMath.wrapAngle(angle - lastAngle).toDouble())) > s.turningDegPerFrame
        lastAngle = angle
    }

    /** True (keep waiting) until every stick is back in the centre. */
    private fun rearm(s: TrickInputSettings, vararg sticks: Vector2f): Boolean {
        if (!latched) return false
        if (sticks.all { it.length() < s.flick.deadZone }) {
            latched = false
            history.clear()
        }
        return latched
    }

    private fun fire(trick: TrickType): TrickType {
        latched = true
        shoveUntil = -1f
        popTime = Float.NEGATIVE_INFINITY
        flickIt.reset()
        return trick
    }
}

private const val TRICK = "trick"
private const val POP_SPEED_SEC = 0.1f

