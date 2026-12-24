package com.pafoid.skate.engine.animation.hold

import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** What gameplay says about the hands this frame. */
data class HoldInput(
    val style: HoldStyle = HoldStyle.UNARMED,
    val grips: HeldGrips = style.grips,
    val firstPerson: Boolean = false,
    /** Changes with the thing in hand; a change draws the new one. */
    val key: String = "",
    val drawSeconds: Float = 0.3f,
    /** 0 at the hip, 1 aimed. */
    val raised: Float = 0f,
    /** Put away: climbing, swimming, riding. */
    val stowed: Boolean = false,
    /** A shot or a throw left this frame, with this strength. */
    val shot: Float = 0f,
    val punch: Boolean = false,
    /** 0 to 1, null while not reloading. */
    val reload: Float? = null,
    /** False while the thing in hand is spent (a grenade just thrown). */
    val loaded: Boolean = true,
    /** Metres per second over the ground. */
    val speed: Float = 0f,
    /** Degrees, + down; a first-person camera already carries it. */
    val aimPitch: Float = 0f,
) {
    internal val busy: Boolean get() = raised > 0f || shot > 0f || reload != null
}

/**
 * Turns [HoldInput] into a [WeaponHold] over time: drawing, aiming, recoil, the left hand's trip to the magazine, the
 * throw and the punches. All made in code, so any weapon of a class moves without a clip.
 */
class HoldMotion {
    private var key: String? = null
    private var drawn = 0f
    private var raised = 0f
    private var alertFor = 0f
    private var up = 0f
    private var fetched = 1f
    private val recoil = Recoil()
    private var reloading = 0f
    private var progress = 0f
    private val toss = ThrowMotion()
    private val punches = PunchMotion()
    private var stride = 0f
    private var pace = 0f

    /** False when the hands have nothing to show (thrown and not replaced yet). */
    var objectShown = true
        private set

    fun update(dt: Float, input: HoldInput, out: WeaponHold) {
        advance(dt, input)
        val style = input.style
        val grips = input.grips
        val spot = spotOf(input)
        out.firstPerson = input.firstPerson
        out.blade = style.blade
        out.aimPitch = if (input.firstPerson) 0f else input.aimPitch * smooth(up)
        out.main = grips.main
        out.mainShape = if (style.thrown && !objectShown) HandShape.OPEN else style.mainShape
        out.supportShape = style.supportShape
        val towardSight = if (input.key.isEmpty() || style.thrown) 0f else smooth(raised) * drawn
        val sight = Vector3f(grips.main.position).sub(grips.sight).add(0f, 0f, style.sightAhead)
        val aimed = sight.add((style.reload * smooth(reloading)).position)
        out.position.set(spot.position).lerp(aimed, towardSight).add(recoil.back)
        out.rotation.set(spot.rotation).slerp(Quaternionf(), towardSight).mul(recoil.up)
        out.weight = if (input.firstPerson) 1f else if (input.key.isEmpty()) 0f else smooth(drawn)
        out.support = supportOf(input, spot)
        out.supportWeight = if (style.twoHanded && !(input.firstPerson && input.stowed)) 1f else 0f
    }

    private fun advance(dt: Float, input: HoldInput) {
        if (key != input.key) takeOut(input)
        val step = dt / max(input.drawSeconds, MIN_DRAW)
        drawn = if (input.stowed) max(0f, drawn - step) else min(1f, drawn + step)
        alertFor = if (input.busy) ALERT_HOLD else max(0f, alertFor - dt)
        up = approach(up, if (alertFor > 0f) 1f else 0f, dt * ALERT_RATE)
        raised = if (input.firstPerson) input.raised else approach(raised, input.raised, dt * ALERT_RATE)
        recoil.advance(dt, if (input.style.thrown) 0f else input.shot)
        toss.advance(dt, input.style.thrown && input.shot > 0f)
        punches.advance(dt, input.punch)
        progress = input.reload ?: progress
        reloading += ((if (input.reload != null) 1f else 0f) - reloading) * (1f - exp(-RELOAD_RATE * dt))
        pace += (input.speed - pace) * (1f - exp(-PACE_RATE * dt))
        stride = (stride + dt * pace * STRIDE) % TURN
        objectShown = !input.style.thrown || (input.loaded && toss.over)
        fetched = if (objectShown) min(1f, fetched + dt / FETCH) else 0f
    }

    private fun takeOut(input: HoldInput) {
        key = input.key
        drawn = if (input.firstPerson) 0f else drawn
        recoil.stop()
        reloading = 0f
        toss.stop()
        fetched = 1f
    }

    private fun spotOf(input: HoldInput): HoldSpot {
        val style = input.style
        val calm = if (input.firstPerson) style.ready else style.lowered.toward(style.ready, smooth(up))
        var spot = calm + style.reload * smooth(reloading)
        if (style.thrown) spot = toss.spot(calm, fetched)
        if (input.firstPerson) spot = spot + bob() + PUT_AWAY * (1f - smooth(drawn))
        return if (input.key.isEmpty()) spot + punches.spot(left = false) else spot
    }

    private fun bob(): HoldSpot {
        val size = min(1f, pace / RUN) * (1f - raised * AIMED_STILL)
        return HoldSpot(sin(stride) * BOB * size, abs(cos(stride)) * BOB * size, 0f)
    }

    /** The left palm on the object, or on its way to the magazine and back. */
    private fun supportOf(input: HoldInput, spot: HoldSpot): PalmGrip {
        if (input.key.isEmpty()) return leftFist(input.style.ready, spot)
        val rest = input.grips.support ?: input.style.grips.support ?: PalmGrip(input.grips.main.position)
        return MagazineTrip.grip(rest, input.grips.magazine, progress, reloading.coerceIn(0f, 1f))
    }

    /** Mirrors the right fist; the grip is relative to the right one, which carries nothing. */
    private fun leftFist(ready: HoldSpot, spot: HoldSpot): PalmGrip {
        val right = spot.rotation
        val shift = spot.position.sub(ready.position.add(punches.spot(left = false).position))
        val left = ready + punches.spot(left = true)
        val position = left.position.mul(-1f, 1f, 1f).add(shift).sub(spot.position)
        val toRight = Quaternionf(right).conjugate()
        return PalmGrip(toRight.transform(position), Quaternionf(toRight).mul(left.copy(yaw = -left.yaw).rotation))
    }

    private companion object {
        const val TURN = (2 * PI).toFloat()
        const val MIN_DRAW = 0.15f
        const val ALERT_HOLD = 2.5f
        const val ALERT_RATE = 6f
        const val RELOAD_RATE = 10f
        const val PACE_RATE = 8f
        const val STRIDE = 2.6f
        const val RUN = 5f
        const val BOB = 0.007f
        const val AIMED_STILL = 0.85f
        const val FETCH = 0.25f

        val PUT_AWAY = HoldSpot(0f, 0.34f, -0.08f, pitch = -35f)

        fun approach(from: Float, to: Float, step: Float): Float =
            if (to > from) min(to, from + step) else max(to, from - step)
    }
}
