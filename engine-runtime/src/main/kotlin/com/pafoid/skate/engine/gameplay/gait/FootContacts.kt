package com.pafoid.skate.engine.gameplay.gait

import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.gameplay.ik.FootIkLegs
import com.pafoid.skate.engine.gameplay.ik.LegIk
import com.pafoid.skate.engine.gameplay.ik.Sole
import com.pafoid.skate.engine.gameplay.ik.SolePoint
import org.joml.Matrix4f
import org.joml.Vector3f
import org.joml.Vector3fc

/**
 * When the feet of an animated character come down, read from the pose itself: a foot that went ahead of the body
 * touches the floor of its clip, the model's origin. All in model space, so it holds for any clip, speed and size.
 */
internal class FootContacts private constructor(val skeleton: Skeleton, private val feet: List<Foot>) {
    private val parents = IkPass.parentsOf(skeleton)
    private var lastMoved = Float.NEGATIVE_INFINITY
    private var gap = Float.POSITIVE_INFINITY

    /**
     * True when a foot came down with this [pose], false when none did, null when the legs are not seen to walk: a
     * character without a walk clip, or one off screen that is animated a few times a second. [travel] is the way the
     * body goes, [clock] the seconds of the game.
     */
    fun update(pose: Array<Matrix4f>, travel: Vector3fc, dt: Float, clock: Float): Boolean? {
        val moved = feet.map { it.place(parents, pose) }.any { it }
        if (moved) {
            gap = clock - lastMoved
            lastMoved = clock
        }
        val seen = maxOf(gap, clock - lastMoved) <= maxOf(SEEN_SECONDS, dt * SEEN_FRAMES)
        if (!seen) {
            feet.forEach { it.stand() }
            return null
        }
        return feet.map { it.lands(travel) }.any { it }
    }

    /** The feet that came down with the last [update], where [pose] has them in the [world]. */
    fun landed(pose: Array<Matrix4f>, world: Matrix4f): List<Footfall> =
        feet.withIndex().filter { it.value.down }.map { (i, foot) -> foot.fall(i == LEFT, parents, pose, world) }

    private class Foot(private val sole: Sole, private val leg: Float) {
        private val points = List(sole.count) { SolePoint() }
        private val before = Vector3f()
        private val step = Vector3f()
        private var height = 0f
        private var falls = false

        /** It came down just now. */
        var down = false
            private set

        /** On its way past the body. */
        private var swings = false

        /** Off the floor on its way past the body, and not down since. */
        private var lifted = false

        /** How far it has gone back from the farthest point it reached in its last direction. */
        private var turned = 0f

        fun place(parents: IntArray, pose: Array<Matrix4f>): Boolean {
            sole.place(parents, pose, WORLD, points)
            val now = points.first().at
            step.set(now).sub(before)
            before.set(now)
            val lowest = points.minOf { it.at.y }
            falls = lowest < height
            height = lowest
            return step.length() > leg * STILL
        }

        fun stand() {
            swings = false
            lifted = false
            turned = 0f
            down = false
        }

        fun fall(left: Boolean, parents: IntArray, pose: Array<Matrix4f>, world: Matrix4f): Footfall {
            val now = List(sole.count) { SolePoint() }
            sole.place(parents, pose, world, now)
            return Footfall(left, now.first().at, now.last().at)
        }

        fun lands(travel: Vector3fc): Boolean {
            val way = step.dot(travel)
            turned = (turned + if (swings) -way else way).coerceAtLeast(0f)
            if (turned > leg * SWING) {
                turned = 0f
                swings = !swings
            }
            val low = height < leg * LOW
            if (swings && !low) lifted = true
            val lands = lifted && (low || !swings && !falls && height < leg * FLOATING)
            if (lands) lifted = false
            down = lands
            return lands
        }
    }

    companion object {
        private val WORLD = Matrix4f()

        /** As in [LegIk.humanoid]. */
        private const val LEFT = 0

        /** A pose older than this is no sight of a step. */
        private const val SEEN_SECONDS = 0.05f
        private const val SEEN_FRAMES = 1.5f

        /** Shares of the leg. */
        private const val STILL = 1e-5f
        private const val SWING = 0.15f
        private const val LOW = 0.03f

        /** A foot that its clip never brings all the way down lands when it goes back below this height. */
        private const val FLOATING = 0.15f

        /** Null for a rig without two humanoid legs. */
        fun of(skeleton: Skeleton): FootContacts? {
            val legs = LegIk.humanoid().map { FootIkLegs.resolve(it, skeleton) ?: return null }
            return FootContacts(skeleton, legs.map { Foot(Sole(skeleton, it), lengthOf(skeleton, it)) })
        }

        private fun lengthOf(skeleton: Skeleton, leg: LegIk): Float {
            val parents = IkPass.parentsOf(skeleton)
            val rest = Array(skeleton.boneCount) { skeleton.bones[it]?.bindLocalTransform ?: Matrix4f() }
            val (hip, knee, ankle) = listOf(leg.rootBone, leg.midBone, leg.endBone).map { name ->
                val bone = requireNotNull(skeleton.getBoneByName(name)).index
                IkSolvers.globalOf(parents, rest, bone).getTranslation(Vector3f())
            }
            return hip.distance(knee) + knee.distance(ankle)
        }
    }
}
