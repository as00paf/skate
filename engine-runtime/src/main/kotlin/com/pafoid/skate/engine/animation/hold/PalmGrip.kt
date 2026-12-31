package com.pafoid.skate.engine.animation.hold

import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * Where a palm rests, in metres. Unturned, the fingers point along +Z and the thumb is on the +Y side, so the right
 * palm faces +X and the left one -X: two hands closing on something held out in front.
 */
data class PalmGrip(val position: Vector3f = Vector3f(), val rotation: Quaternionf = Quaternionf()) {
    /** This grip on an object standing at [placed]. */
    fun on(placed: Matrix4f): PalmGrip = PalmGrip(
        placed.transformPosition(Vector3f(position)),
        placed.getUnnormalizedRotation(Quaternionf()).normalize().mul(rotation),
    )
}

/**
 * The points of a held object that matter to who holds it, in its own space (barrel along +Z, up +Y, metres):
 * [main] for the right hand, [support] for the left (null: held in one hand), the [sight] that aiming brings in front
 * of the eye, and the [magazine] the left hand fetches in a reload.
 */
data class HeldGrips(
    val main: PalmGrip = PalmGrip(),
    val support: PalmGrip? = null,
    val sight: Vector3f = Vector3f(0f, 0.1f, 0f),
    val magazine: Vector3f = Vector3f(0f, -0.05f, 0.02f),
)

/** How far the fingers close, degrees per joint from the knuckle out. */
enum class HandShape(internal val curls: Map<Finger, List<Float>>) {
    OPEN(uniform(10f, 15f, 10f, thumb = listOf(0f, 0f, 0f))),
    FIST(uniform(75f, 95f, 60f, thumb = listOf(15f, 35f, 40f))),
    GRIP(uniform(55f, 75f, 45f, thumb = listOf(10f, 25f, 25f))),
    TRIGGER(
        uniform(55f, 75f, 45f, thumb = listOf(10f, 25f, 25f)) + (Finger.INDEX to listOf(15f, 45f, 25f)),
    ),
    HOOK(
        uniform(15f, 85f, 55f, thumb = listOf(-35f, 0f, 0f)) + (Finger.PINKY to listOf(15f, 10f, 10f)),
    ),
    CUP(uniform(30f, 55f, 35f, thumb = listOf(0f, 15f, 15f))),
}

private fun uniform(first: Float, second: Float, third: Float, thumb: List<Float>): Map<Finger, List<Float>> =
    Finger.entries.associateWith { if (it == Finger.THUMB) thumb else listOf(first, second, third) }
