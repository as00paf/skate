package com.pafoid.skate.engine.ecs

import com.pafoid.skate.engine.ecs.components.Transform
import org.joml.Matrix3f
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.abs

private const val ORTHOGONAL_STEPS = 12
private const val ORTHOGONAL_ENOUGH = 1e-6f

/**
 * Rewrites this local pose, given under a parent whose world matrix is [from], so that it is the same world pose under
 * a parent whose world matrix is [to]. The position is exact. A turned object under a parent scaled unevenly is
 * sheared, which a Transform cannot hold: it gets the closest rotation and scale. False, with nothing changed, when
 * one of the parents has a scale of zero.
 */
fun Transform.keepPlace(from: Matrix4f, to: Matrix4f): Boolean {
    val possible = from == to || (from.determinant() != 0f && to.determinant() != 0f)
    if (possible && from != to) moveBetween(from, to)
    return possible
}

private fun Transform.moveBetween(from: Matrix4f, to: Matrix4f) {
    val change = Matrix4f(to).invert().mul(from)
    val axes = change.get3x3(Matrix3f()).rotate(orientation)
    val mirror = if (axes.determinant() < 0f) -1f else 1f
    axes.scale(mirror, 1f, 1f)

    val rotation = closestRotation(axes)
    change.transformPosition(translation)
    scale.mul(mirror * along(rotation, axes, 0), along(rotation, axes, 1), along(rotation, axes, 2))
    setOrientation(rotation.getNormalizedRotation(Quaternionf()))
}

private fun along(rotation: Matrix3f, axes: Matrix3f, column: Int): Float =
    rotation.getColumn(column, Vector3f()).dot(axes.getColumn(column, Vector3f()))

/** The rotation of the polar decomposition of [axes] with its columns normalized (Newton's iteration). */
private fun closestRotation(axes: Matrix3f): Matrix3f {
    val rotation = Matrix3f(axes)
    for (i in 0..2) rotation.setColumn(i, axes.getColumn(i, Vector3f()).normalize())
    repeat(ORTHOGONAL_STEPS) {
        if (abs(rotation.determinant() - 1f) < ORTHOGONAL_ENOUGH) return rotation
        rotation.add(Matrix3f(rotation).invert().transpose()).scale(0.5f)
    }
    return rotation
}
