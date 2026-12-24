package com.pafoid.skate.engine.animation.hold

import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private const val LONG_AGO = 100f

internal fun smooth(t: Float): Float = t.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

/** A shot's push back and up, fading out. */
internal class Recoil {
    private var kick = 0f

    val back: Vector3f get() = Vector3f(0f, LIFT * kick, -BACK * kick)
    val up: Quaternionf get() = Quaternionf().rotationX(-Math.toRadians((DEGREES * kick).toDouble()).toFloat())

    fun advance(dt: Float, shot: Float) {
        kick = max(kick * exp(-FADE * dt), min(MOST, shot))
    }

    fun stop() {
        kick = 0f
    }

    private companion object {
        const val FADE = 11f
        const val MOST = 1.6f
        const val BACK = 0.035f
        const val LIFT = 0.006f
        const val DEGREES = 3.5f
    }
}

/** The arm is back when the throw leaves, follows through, drops, and comes up again with the next one. */
internal class ThrowMotion {
    private var since = LONG_AGO

    val over: Boolean get() = since > OVER

    fun advance(dt: Float, thrown: Boolean) {
        since = if (thrown) 0f else min(LONG_AGO, since + dt)
    }

    fun stop() {
        since = LONG_AGO
    }

    fun spot(ready: HoldSpot, fetched: Float): HoldSpot = when {
        since < BACK -> ready.toward(COCKED, since / BACK)
        since < REACH -> COCKED.toward(RELEASED, share(BACK, REACH))
        since < OVER -> RELEASED.toward(SPENT, smooth(share(REACH, OVER)))
        else -> SPENT.toward(ready, smooth(fetched))
    }

    private fun share(from: Float, to: Float) = (since - from) / (to - from)

    private companion object {
        const val BACK = 0.05f
        const val REACH = 0.16f
        const val OVER = 0.4f
        val COCKED = HoldSpot(0.28f, -0.02f, 0.2f, pitch = 80f)
        val RELEASED = HoldSpot(0.05f, 0.04f, 0.45f, pitch = -5f)
        val SPENT = HoldSpot(0.2f, 0.5f, 0.25f, pitch = -30f)
    }
}

/** Quick punches come from the other fist each time. */
internal class PunchMotion {
    private var since = LONG_AGO
    private var left = false

    fun advance(dt: Float, punch: Boolean) {
        if (punch) left = !left && since < COMBO
        since = if (punch) 0f else min(LONG_AGO, since + dt)
    }

    fun spot(left: Boolean): HoldSpot =
        if (left != this.left || since > SECONDS) HoldSpot.REST else PUNCHED * sin(PI.toFloat() * since / SECONDS)

    private companion object {
        const val SECONDS = 0.28f
        const val COMBO = 0.8f
        val PUNCHED = HoldSpot(-0.1f, -0.08f, 0.2f, pitch = -35f)
    }
}

/** The left hand's way in a reload: to the magazine, down with it, and back. */
internal object MagazineTrip {
    private const val PULL = 0.15f

    /** The left palm under something, fingers across it to the right. */
    private val UNDER: Quaternionf = Quaternionf().rotationZ(-(PI / 2).toFloat())

    fun grip(rest: PalmGrip, magazine: Vector3f, progress: Float, share: Float): PalmGrip {
        val away = share * reach(progress)
        if (away <= 0f) return rest
        val at = Vector3f(magazine).add(0f, -PULL * pulled(progress), 0f)
        return PalmGrip(Vector3f(rest.position).lerp(at, away), Quaternionf(rest.rotation).slerp(UNDER, away))
    }

    private fun reach(progress: Float): Float = min(smooth(progress / 0.2f), smooth((1f - progress) / 0.22f))

    private fun pulled(progress: Float): Float =
        min(smooth((progress - 0.2f) / 0.2f), smooth((0.62f - progress) / 0.17f))
}
