package com.pafoid.skate.engine.gameplay.ik

import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Matrix4f
import org.joml.Vector3f

/** A point under a foot, with the way from it to the edge of the shoe. World space. */
internal class SolePoint(val at: Vector3f = Vector3f(), val side: Vector3f = Vector3f())

/**
 * Heel, ball and toe tip, each in the frame of the bone that carries it. Without toes only the point under the ankle.
 */
internal class Sole(skeleton: Skeleton, leg: LegIk) {
    private class Point(val bone: Int, val local: Vector3f, val side: Vector3f)

    val root = indexOf(skeleton, leg.rootBone)
    val mid = indexOf(skeleton, leg.midBone)
    val end = indexOf(skeleton, leg.endBone)
    private val points: List<Point>

    private val pelvis = skeleton.getBoneByName(leg.rootBone)?.let { IkPass.parentsOf(skeleton)[it.index] } ?: -1

    /** From the heel to the toes of the bind pose, in the frame of the bone above the leg; zero without toes. */
    private val forward = Vector3f()
    val count: Int get() = points.size

    init {
        val foot = skeleton.getBoneByName(leg.endBone)
        val toes = foot?.children?.firstOrNull()
        fun at(name: String) = DeckFeet.bindPose(skeleton, name) ?: Matrix4f()
        val side = Vector3f()
        fun point(name: String, on: Vector3f): Point {
            val toBone = at(name).invert()
            val local = toBone.transformPosition(Vector3f(on.x, 0f, on.z))
            return Point(indexOf(skeleton, name), local, toBone.transformDirection(Vector3f(side)))
        }
        val ankle = at(leg.endBone).getTranslation(Vector3f())
        points = if (toes == null) {
            listOf(point(leg.endBone, ankle))
        } else {
            val ball = at(toes.name).getTranslation(Vector3f())
            side.set(ball).sub(ankle).setComponent(1, 0f)
            forward.set(side).normalize()
            skeleton.getAllBones().firstOrNull { it.index == pelvis }
                ?.let { at(it.name).invert().transformDirection(forward) }
            side.cross(WORLD_UP).mul(SIDE_SHARE)
            val tip = toes.children.firstOrNull()?.let { at(it.name).getTranslation(Vector3f()) }
                ?: Vector3f(ankle).lerp(ball, 1f + TIP_SHARE)
            val heel = Vector3f(ankle).lerp(ball, -HEEL_SHARE)
            listOf(point(leg.endBone, heel), point(toes.name, ball), point(toes.name, tip))
        }
    }

    /** Model space, the way the knee bends. */
    fun forward(parents: IntArray, locals: Array<Matrix4f>): Vector3f {
        val ahead = Vector3f(forward)
        return if (pelvis < 0) ahead else IkSolvers.globalOf(parents, locals, pelvis).transformDirection(ahead)
    }

    fun place(parents: IntArray, locals: Array<Matrix4f>, world: Matrix4f, out: List<SolePoint>) {
        val bone = Matrix4f()
        points.forEachIndexed { i, p ->
            IkSolvers.globalOf(parents, locals, p.bone, bone).transformPosition(p.local, out[i].at)
            world.transformPosition(out[i].at)
            world.transformDirection(bone.transformDirection(p.side, out[i].side))
        }
    }

    private fun indexOf(skeleton: Skeleton, name: String) = skeleton.getBoneByName(name)?.index ?: 0

    private companion object {
        /** Shares of the way from the ankle to the ball of the foot. */
        const val HEEL_SHARE = 0.57f
        const val TIP_SHARE = 0.5f
        const val SIDE_SHARE = 0.42f
    }
}
