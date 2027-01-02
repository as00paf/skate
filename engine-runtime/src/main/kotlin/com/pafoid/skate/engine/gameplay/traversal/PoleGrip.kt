package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.animation.MotionWarp
import com.pafoid.skate.engine.animation.hold.ArmsRig
import com.pafoid.skate.engine.animation.hold.HandShape
import com.pafoid.skate.engine.animation.hold.PalmGrip
import com.pafoid.skate.engine.animation.ik.CarrySide
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.ecs.components.ClimbKind
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.WeakHashMap
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.sin

/** What he closes his hands and legs around, in metres: [depth] from the face he holds to the axis. */
class PoleSection(val depth: Float, val halfWidth: Float)

/** How a character holds a pole while he climbs, holds still or slides. */
class PoleMotion(val section: PoleSection) {
    /** Metres climbed, without the slides: the hands and feet step by it. */
    var climbed = 0f
        private set

    /** 0 climbing, 1 sliding. */
    var slide = 0f
        private set
    private var slideSeconds = 0f
    private var seconds = 0f

    /** Radians, + forward: close to the pole, with a small sway in a slide. */
    val lean: Float get() = LEAN + MotionWarp.ease(slide) * SWAY * sin(slideSeconds * SWAY_PACE)

    /** The share of the slide's speed he has after [dt] more: he lets himself go, he does not drop. */
    fun slidePace(dt: Float): Float = (slide + dt / CHANGE_SECONDS).coerceAtMost(1f)

    fun advance(rise: Float, sliding: Boolean, dt: Float) {
        seconds += dt
        if (sliding) slideSeconds += dt else climbed += rise
        slide = (slide + if (sliding) dt / CHANGE_SECONDS else -dt / CHANGE_SECONDS).coerceIn(0f, 1f)
    }

    /** 0..1: he reaches for the pole within [REACH_SECONDS]. */
    val hold: Float get() = MotionWarp.ease(seconds / REACH_SECONDS)

    private companion object {
        const val CHANGE_SECONDS = 0.2f
        const val REACH_SECONDS = 0.2f
        const val LEAN = 0.07f
        const val SWAY = 0.05f
        const val SWAY_PACE = 5f
    }
}

/**
 * Hands and feet on a pole. Climbing, one hand holds while the other reaches past it, and the feet clamp the pole, then
 * draw up together; every place on the pole follows from the metres climbed, so it stays put when he does and goes
 * backward when he climbs down. Sliding is one pose: both hands around the pole, the legs wrapped behind it.
 */
object PoleGrip {
    private val rigs = WeakHashMap<Skeleton, PoleRig?>()

    /** Empty on a skeleton without humanoid arms and legs. [world]: the character on the pole. [cycle]: metres. */
    fun goals(motion: PoleMotion, skeleton: Skeleton, world: Matrix4f, gap: Float, cycle: Float): List<TraversalGoal> {
        val rig = synchronized(rigs) { rigs.getOrPut(skeleton) { PoleRig.of(skeleton) } } ?: return emptyList()
        val scale = world.getScale(Vector3f()).y
        val pole = Pole(motion.section.halfWidth / scale, motion.section.depth / scale, gap / scale)
        val steps = motion.climbed / cycle
        val slide = MotionWarp.ease(motion.slide)
        return SIDES.flatMap { side ->
            val hand = Step.of(steps - if (side.left) 0f else 0.5f, HAND_HOLDS, cycle / scale)
            val foot = Step.of(steps - FEET_AT - if (side.left) 0f else FEET_APART, FOOT_HOLDS, cycle / scale)
            listOf(hand(rig, pole, side, hand, slide), foot(rig, pole, side, foot, slide))
        }.map { it.inWorld(world) }
    }

    private fun hand(rig: PoleRig, pole: Pole, side: Side, step: Step, slide: Float): TraversalGoal {
        val apart = if (side.left) SLIDE_HANDS_APART else -SLIDE_HANDS_APART
        val height = mix(HAND_HEIGHT * rig.reach + step.height, (SLIDE_HAND_HEIGHT + apart) * rig.reach, slide)
        val off = pole.half + PALM_GAP + step.lift * HAND_LIFT * (1f - slide)
        val shoulder = rig.shoulders.getValue(side)
        val palm = PalmGrip(
            Vector3f(side.x * off, shoulder.y + height, pole.axis + maxOf(pole.half - KNUCKLES, 0f)),
            Quaternionf().rotateX(-radians(HAND_PITCH)),
        )
        val wrist = Vector3f()
        val turn = Quaternionf()
        rig.arms.hand(side.carry).wristFor(palm, wrist, turn)
        val elbow = Vector3f(side.x * ELBOW_OUT, -1f, ELBOW_BACK).add(shoulder)
        return TraversalGoal(side.hand, wrist, 1f, turn, elbow, HandShape.GRIP)
    }

    private fun foot(rig: PoleRig, pole: Pole, side: Side, step: Step, slide: Float): TraversalGoal {
        val hip = rig.hips.getValue(side)
        val clamped = Vector3f(side.x * (pole.half + ANKLE_GAP), hip.y - FOOT_DROP * rig.leg + step.height, pole.axis)
        clamped.x += side.x * step.lift * FOOT_LIFT
        val behind = pole.axis + pole.half + if (side.left) WRAP_NEAR else WRAP_FAR
        val wrapped = Vector3f(side.x * WRAP_SIDE, hip.y - WRAP_DROP * rig.leg, behind)
        val turn = footTurn(side, FOOT_OUT, FOOT_PITCH, FOOT_ROLL)
            .slerp(footTurn(side, WRAP_OUT, WRAP_PITCH, WRAP_ROLL), slide).mul(rig.feet.getValue(side))
        val knee = Vector3f(side.x * mix(KNEE_OUT, WRAP_KNEE_OUT, slide), 0f, 1f).add(hip)
        return TraversalGoal(side.foot, clamped.lerp(wrapped, slide), 1f, turn, knee)
    }

    /** Degrees: the toes [out] to the side and [down], the sole turned [inward] to the pole. */
    private fun footTurn(side: Side, out: Float, down: Float, inward: Float) = Quaternionf()
        .rotateY(side.x * radians(out)).rotateX(radians(down)).rotateZ(-side.x * radians(inward))

    private fun mix(a: Float, b: Float, share: Float) = a + (b - a) * share

    private fun radians(degrees: Float) = Math.toRadians(degrees.toDouble()).toFloat()

    /** In model units, in front of the character: [axis] is how far. */
    private class Pole(val half: Float, depth: Float, gap: Float) {
        val axis = gap + depth
    }

    /** Where a hand or foot is about the middle of its stroke; [lift] 0..1 while it is on its way to the next hold. */
    private class Step(val height: Float, val lift: Float) {
        companion object {
            /** It holds for [holds] of each cycle of [travel] metres: the body passes it by at its own pace. */
            fun of(cycles: Float, holds: Float, travel: Float): Step {
                val at = cycles - floor(cycles)
                val stroke = holds * travel
                if (at < holds) return Step(stroke / 2f - at * travel, 0f)
                val reach = (at - holds) / (1f - holds)
                return Step(stroke * (MotionWarp.ease(reach) - 0.5f), sin(reach * PI.toFloat()))
            }
        }
    }

    /** [x]: a character that faces +Z has its left at +X. */
    private enum class Side(val left: Boolean, val hand: String, val foot: String, val carry: CarrySide) {
        LEFT(true, TraversalGoals.LEFT_HAND, TraversalGoals.LEFT_FOOT, CarrySide.LEFT),
        RIGHT(false, TraversalGoals.RIGHT_HAND, TraversalGoals.RIGHT_FOOT, CarrySide.RIGHT);

        val x: Float get() = if (left) 1f else -1f
    }

    private val SIDES = Side.entries

    /** Measured on the bind pose. */
    @Suppress("LongParameterList") // one rig's measures
    private class PoleRig(
        val arms: ArmsRig,
        val shoulders: Map<Side, Vector3f>,
        val hips: Map<Side, Vector3f>,
        val feet: Map<Side, Quaternionf>,
        val reach: Float,
        val leg: Float,
    ) {
        companion object {
            private const val LEFT_LEG_BONES = 3
            private val LEG = listOf(
                HumanoidBone.LEFT_UPPER_LEG, HumanoidBone.LEFT_LOWER_LEG, HumanoidBone.LEFT_FOOT,
                HumanoidBone.RIGHT_UPPER_LEG, HumanoidBone.RIGHT_FOOT,
            )

            fun of(skeleton: Skeleton): PoleRig? {
                val arms = ArmsRig.of(skeleton)
                val bones = skeleton.getAllBones().associateBy { HumanoidBone.fromName(it.name) }
                val legBones = LEG.mapNotNull { bones[it] }
                if (arms == null || legBones.size < LEG.size) return null
                val leg = legBones.map { IkSolvers.globalOf(arms.parents, arms.bind, it.index) }
                val (hip, knee, foot) = leg
                val (rightHip, rightFoot) = leg.drop(LEFT_LEG_BONES)
                return PoleRig(
                    arms,
                    SIDES.associateWith { arms.positionOf(arms.bind, arms.hand(it.carry).upper) },
                    mapOf(Side.LEFT to at(hip), Side.RIGHT to at(rightHip)),
                    mapOf(Side.LEFT to turnOf(foot), Side.RIGHT to turnOf(rightFoot)),
                    arms.right.reach,
                    at(hip).distance(at(knee)) + at(knee).distance(at(foot)),
                )
            }

            private fun at(bone: Matrix4f) = bone.getTranslation(Vector3f())
            private fun turnOf(bone: Matrix4f) = bone.getUnnormalizedRotation(Quaternionf()).normalize()
        }
    }

    /** Shares of a cycle: how long a hand and a foot hold, and when the feet draw up. */
    private const val HAND_HOLDS = 0.7f
    private const val FOOT_HOLDS = 0.65f
    private const val FEET_AT = 0.1f
    private const val FEET_APART = 0.08f

    /** Arm lengths over the shoulder. */
    private const val HAND_HEIGHT = 0.25f
    private const val SLIDE_HAND_HEIGHT = 0.35f
    private const val SLIDE_HANDS_APART = 0.2f

    /** Leg lengths under the hip joint. */
    private const val FOOT_DROP = 0.55f
    private const val WRAP_DROP = 0.65f

    /** Metres of the character's own size. */
    private const val PALM_GAP = 0.005f
    private const val HAND_LIFT = 0.015f

    /** From the palm to the knuckles, which go to the pole's far edge, so the fingers close around it. */
    private const val KNUCKLES = 0.035f
    private const val ANKLE_GAP = 0.05f
    private const val FOOT_LIFT = 0.02f
    private const val WRAP_NEAR = 0.08f
    private const val WRAP_FAR = 0.15f
    private const val WRAP_SIDE = 0.03f

    /** Ways the elbows and knees bend, from the shoulder and the hip joint. */
    private const val ELBOW_OUT = 0.6f
    private const val ELBOW_BACK = -0.2f
    private const val KNEE_OUT = 0.15f
    private const val WRAP_KNEE_OUT = 0.6f

    /** Degrees. */
    private const val HAND_PITCH = 25f
    private const val FOOT_OUT = 10f
    private const val FOOT_PITCH = 30f
    private const val FOOT_ROLL = 25f
    private const val WRAP_OUT = -40f
    private const val WRAP_PITCH = 50f
    private const val WRAP_ROLL = 20f
}

/** Only a wall has a clip for the way down; on a ladder or pole the up clip goes backward. */
internal fun passTime(c: TraversalComponent, hold: ClimbHold, rise: Float, dt: Float) {
    val slides = c.pose == TraversalComponent.POLE_SLIDE
    hold.pole?.advance(rise, slides, dt)
    val backward = rise < 0f && hold.kind != ClimbKind.WALL
    if (!slides) c.time += if (backward) -dt else dt
}
