package com.pafoid.skate.engine.gameplay.skate.customize

import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Matrix3f
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/** Where the preview camera and the upright board go for one skater pose. */
class LookPreviewShot(
    val eye: Vector3f,
    val lookAt: Vector3f,
    val board: Vector3f,
    val boardRotation: Quaternionf,
) {
    companion object {
        private val SIDES = floatArrayOf(1f, -1f, 3f, -3f)

        /**
         * Frames a skater standing at [feet] and facing [yaw] (radians, 0 = +Z). [clearance] gives the free share of
         * the way between two points: the shot moves around the skater to the side with the most room, and comes
         * closer when every side is blocked.
         */
        fun of(
            tuning: LookPreviewTuning,
            feet: Vector3f,
            yaw: Float,
            aspect: Float,
            clearance: (Vector3f, Vector3f) -> Float = { _, _ -> 1f },
        ): LookPreviewShot {
            var best: LookPreviewShot? = null
            var room = 0f
            for (side in SIDES) {
                val shot = from(tuning, feet, yaw + Math.toRadians((tuning.angle * side).toDouble()).toFloat(), aspect)
                val chest = Vector3f(feet).add(0f, tuning.aimHeight, 0f)
                val free = clearance(chest, shot.eye).coerceIn(0f, 1f)
                if (best == null || free > room) {
                    room = free
                    best = shot.pulledIn(chest, free)
                }
                if (free >= 1f) break
            }
            return checkNotNull(best) { "no side to film from" }
        }

        private fun from(tuning: LookPreviewTuning, feet: Vector3f, heading: Float, aspect: Float): LookPreviewShot {
            val toCamera = Vector3f(sin(heading), 0f, cos(heading))
            val right = Vector3f(toCamera).negate().cross(WORLD_UP)
            val pitch = Math.toRadians(tuning.pitch.toDouble()).toFloat()
            val halfWidth = tuning.distance * tan(Math.toRadians(tuning.fov / 2.0)).toFloat() * aspect
            val lookAt = Vector3f(feet).add(0f, tuning.aimHeight, 0f)
                .fma(tuning.boardGap / 2f - halfWidth * tuning.screenShift, right)
            val eye = Vector3f(lookAt).fma(tuning.distance * cos(pitch), toCamera)
                .add(0f, tuning.distance * sin(pitch), 0f)
            val board = Vector3f(feet).fma(tuning.boardGap, right).add(0f, tuning.boardHeight, 0f)
            return LookPreviewShot(eye, lookAt, board, uprightBoard(toCamera))
        }

        /** Nose up, with the underside toward the camera. */
        private fun uprightBoard(toCamera: Vector3f): Quaternionf {
            val deckUp = Vector3f(toCamera).negate()
            val across = Vector3f(deckUp).cross(WORLD_UP)
            return Quaternionf().setFromNormalized(Matrix3f(across, deckUp, Vector3f(WORLD_UP)))
        }
    }

    private fun pulledIn(chest: Vector3f, share: Float): LookPreviewShot =
        if (share >= 1f) this else LookPreviewShot(Vector3f(chest).lerp(eye, share), lookAt, board, boardRotation)
}
