package com.pafoid.skate.engine.gameplay.appearance

import org.joml.Matrix3f
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f

/** Authored rotations are Euler XYZ degrees, as in `Transform.rotation`; [decompose] gives a quaternion. */
object SocketMath {

    /** The same order `TransformSystem` builds local matrices in. */
    fun trs(translation: Vector3f, rotationDeg: Vector3f, scale: Vector3f, out: Matrix4f): Matrix4f =
        out.translation(translation)
            .rotateXYZ(Math.toRadians(rotationDeg.x.toDouble()).toFloat(), Math.toRadians(rotationDeg.y.toDouble()).toFloat(), Math.toRadians(rotationDeg.z.toDouble()).toFloat())
            .scale(scale)

    /** The bone's model-space [boneGlobal], then the socket offset, then the item's own offset, rotation and scale. */
    fun attachment(
        boneGlobal: Matrix4f,
        socket: Socket,
        offset: Vector3f,
        rotationDeg: Vector3f,
        scale: Vector3f,
        out: Matrix4f = Matrix4f(),
    ): Matrix4f {
        val socketMatrix = trs(socket.offset, socket.rotationDeg, ONE, Matrix4f())
        val item = trs(offset, rotationDeg, scale, Matrix4f())
        return out.set(boneGlobal).mul(socketMatrix).mul(item)
    }

    /**
     * Splits [m] into what `Transform` holds: [translation], [rotation] and [scale]. Columns are divided by their
     * scale first (JOML's getNormalizedRotation is wrong for non-uniform scale); no Euler step, so no gimbal lock.
     */
    fun decompose(m: Matrix4f, translation: Vector3f, rotation: Quaternionf, scale: Vector3f) {
        m.getTranslation(translation)
        m.getScale(scale)
        val sx = if (scale.x != 0f) scale.x else 1f
        val sy = if (scale.y != 0f) scale.y else 1f
        val sz = if (scale.z != 0f) scale.z else 1f
        val basis = Matrix3f(
            m.m00() / sx, m.m01() / sx, m.m02() / sx,
            m.m10() / sy, m.m11() / sy, m.m12() / sy,
            m.m20() / sz, m.m21() / sz, m.m22() / sz,
        )
        rotation.setFromNormalized(basis).normalize()
    }

    private val ONE = Vector3f(1f, 1f, 1f)
}
