package com.pafoid.skate.engine.physics3d.destruction

import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * The editor's "Break now" preview of a shatter (PHY-29 §11, slice 29f): where each `.skfracture` piece of a prop at
 * rest would be [t] seconds after it broke, as hull wireframes. Ballistic only (velocity from [DebrisMath.pieceVelocity]
 * plus [gravity], no collisions), anchored pieces stay; nothing touches the scene. Pure.
 */
class BreakPreview(
    val fracture: FractureData,
    private val position: Vector3f,
    private val rotation: Quaternionf,
    private val scale: Vector3f,
    private val breakImpulse: Float,
    private val gravity: Vector3f,
) {
    /** World centres of the pieces at rest. */
    private val centers = fracture.pieces.map { toWorld(it.center, Vector3f()) }

    /** The break point: the pieces' volume-weighted centre, so the push spreads them evenly. */
    val point: Vector3f = Vector3f().also { p ->
        val total = fracture.totalVolume
        if (total > 0f) {
            fracture.pieces.forEachIndexed { i, piece -> p.fma(piece.volume / total, centers[i]) }
        } else if (centers.isNotEmpty()) {
            centers.forEach { p.add(it) }
            p.div(centers.size.toFloat())
        } else {
            p.set(position)
        }
    }

    private val velocities = fracture.pieces.mapIndexed { i, _ ->
        DebrisMath.pieceVelocity(Vector3f(), Vector3f(), position, centers[i], point, breakImpulse)
    }

    /** How far piece [index] has moved [t] seconds after the break (zero for anchored pieces). */
    fun displacement(index: Int, t: Float, dest: Vector3f = Vector3f()): Vector3f {
        if (fracture.pieces[index].anchored || t <= 0f) return dest.zero()
        return dest.set(velocities[index]).mul(t).fma(0.5f * t * t, gravity)
    }

    /** World centre of piece [index] at [t]. */
    fun center(index: Int, t: Float, dest: Vector3f = Vector3f()): Vector3f =
        displacement(index, t, dest).add(centers[index])

    /** Calls [line] with each wireframe edge of every piece at [t] (world space) and the piece's index. */
    fun forEachSegment(t: Float, line: (from: Vector3f, to: Vector3f, piece: Int) -> Unit) {
        val wires = HullWire.of(fracture)
        val offset = Vector3f()
        val a = Vector3f()
        val b = Vector3f()
        fracture.pieces.forEachIndexed { i, piece ->
            displacement(i, t, offset)
            for ((p, q) in wires[i]) {
                line(toWorld(piece.hull[p], a).add(offset), toWorld(piece.hull[q], b).add(offset), i)
            }
        }
    }

    private fun toWorld(local: Vector3f, dest: Vector3f): Vector3f =
        rotation.transform(dest.set(local).mul(scale)).add(position)

    companion object {
        /** Seconds one preview runs before it starts over, while the button is held. */
        const val DURATION = 1.5f

        /** Preview time for a button held for [held] seconds: loops over [DURATION]. */
        fun loopTime(held: Float): Float = if (held <= 0f) 0f else held % DURATION
    }
}
