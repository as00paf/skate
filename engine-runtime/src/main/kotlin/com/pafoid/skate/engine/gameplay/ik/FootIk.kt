package com.pafoid.skate.engine.gameplay.ik

import com.pafoid.skate.engine.animation.ik.BoneOffsetConstraint
import com.pafoid.skate.engine.animation.ik.IkDebugSink
import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkRig
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.animation.ik.IkSpace
import com.pafoid.skate.engine.animation.ik.TwoBoneIkConstraint
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.ecs.components.FootIkComponent
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.utils.WORLD_UP
import kotlinx.serialization.Serializable
import org.joml.Matrix4f
import org.joml.Vector3f
import org.joml.Vector3fc
import java.util.logging.Logger
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/** A bone is a [HumanoidBone] slot name, resolved per rig, or a raw bone name. Mutable: the inspector edits it in place. */
@Serializable
data class LegIk(
    var rootBone: String = "",
    var midBone: String = "",
    var endBone: String = "",
) {
    companion object {
        /** A new list each call: components edit theirs in place. */
        fun humanoid(): MutableList<LegIk> = mutableListOf(
            LegIk(HumanoidBone.LEFT_UPPER_LEG.name, HumanoidBone.LEFT_LOWER_LEG.name, HumanoidBone.LEFT_FOOT.name),
            LegIk(HumanoidBone.RIGHT_UPPER_LEG.name, HumanoidBone.RIGHT_LOWER_LEG.name, HumanoidBone.RIGHT_FOOT.name),
        )
    }
}

class FootIkLeg {
    /** Null when the rig lacks one of the bones (that foot is not planted). */
    var resolved: LegIk? = null

    val foot = Vector3f()
    val probeFrom = Vector3f()
    val probeTo = Vector3f()

    /** Meaningful only when [valid]. */
    val hit = Vector3f()

    /** False when no ground was found under the foot, or it is farther than `maxReach`. */
    var valid = false

    /** Meaningful only when [valid]. */
    val targetNormal = Vector3f(WORLD_UP)

    val normal = Vector3f(WORLD_UP)

    /** Ground height under the foot minus the character's floor. */
    var targetOffset = 0f

    /** Meters, smoothed. */
    var offset = 0f

    var weight = 0f

    var deckWeight = 0f

    /** Sole-to-ankle gap: the foot bone's bind height above the model origin, in model units. */
    var ankleHeight = 0f

    /** Meaningful while [deckWeight] > 0. */
    val deckGoal = Vector3f()

    /** Meaningful while [pushHeld]. */
    val pushGround = Vector3f()

    var pushHeld = false

    /** What a push moves the foot off its clip, so that it stands still on the ground. */
    val stride = FootStride()

    /** Meaningful while [hasPrevFoot]. */
    val prevFoot = Vector3f()
    var hasPrevFoot = false

    /** A swinging foot is placed where it will land. */
    var swinging = false

    /** Meaningful while [swinging]. */
    val landing = Vector3f()

    /** Null for a leg that did not resolve. */
    internal var lift: LegLift? = null

    internal fun reset() {
        lift?.lift?.reset()
        weight = 0f
        offset = 0f
        targetOffset = 0f
        valid = false
        normal.set(WORLD_UP)
        deckWeight = 0f
        pushHeld = false
        hasPrevFoot = false
        swinging = false
    }
}

/**
 * The foot target is the animated foot shifted by the ground's height difference from the character's floor (the
 * model origin), so on flat ground the pose is unchanged and a walk cycle is never pinned in place.
 */
object FootPlacement {

    /** Ground farther than [maxReach] from the floor does not count. */
    fun probe(
        foot: Vector3f,
        floorY: Float,
        probeUp: Float,
        probeDown: Float,
        maxReach: Float,
        leg: FootIkLeg,
        raycast: (from: Vector3f, to: Vector3f) -> PhysicsHit?,
    ): Boolean {
        leg.foot.set(foot)
        leg.probeFrom.set(foot.x, floorY + probeUp, foot.z)
        leg.probeTo.set(foot.x, floorY - probeDown, foot.z)
        val hit = raycast(Vector3f(leg.probeFrom), Vector3f(leg.probeTo))
        leg.valid = hit != null && abs(hit.point.y - floorY) <= maxReach
        if (hit != null && leg.valid) {
            leg.hit.set(hit.point)
            leg.targetNormal.set(hit.normal).also { if (it.lengthSquared() < 1e-6f) it.set(0f, 1f, 0f) else it.normalize() }
            leg.targetOffset = hit.point.y - floorY
        }
        return leg.valid
    }

    /** Returns false (and [out] = [foot]) when the foot is planted or the lookahead is off. */
    fun landingPoint(foot: Vector3f, velocity: Vector3f, seconds: Float, maxDistance: Float, swingSpeed: Float, out: Vector3f): Boolean {
        out.set(foot)
        val speed = sqrt(velocity.x * velocity.x + velocity.z * velocity.z)
        if (seconds <= 0f || maxDistance <= 0f || speed <= swingSpeed) return false
        val distance = minOf(speed * seconds, maxDistance)
        out.add(velocity.x / speed * distance, 0f, velocity.z / speed * distance)
        return true
    }

    /**
     * A walking character's planted foot moves at most as fast as the body; its swinging foot moves faster, so the
     * threshold rises with [bodySpeed].
     */
    fun swingThreshold(swingSpeed: Float, bodySpeed: Float): Float = maxOf(swingSpeed, bodySpeed)

    /**
     * The foot goes to the higher of the ground under it and where it lands, so going up stairs it rises to the next
     * tread before it gets there and does not catch the step's nose.
     */
    fun probeSwing(
        foot: Vector3f,
        landing: Vector3f?,
        floorY: Float,
        probeUp: Float,
        probeDown: Float,
        maxReach: Float,
        leg: FootIkLeg,
        raycast: (from: Vector3f, to: Vector3f) -> PhysicsHit?,
    ): Boolean {
        val here = probe(foot, floorY, probeUp, probeDown, maxReach, leg, raycast)
        leg.swinging = landing != null
        if (landing == null) return here
        leg.landing.set(landing)
        val hit = raycast(Vector3f(landing.x, floorY + probeUp, landing.z), Vector3f(landing.x, floorY - probeDown, landing.z)) ?: return here
        val ahead = hit.point.y - floorY
        if (abs(ahead) > maxReach || (here && ahead <= leg.targetOffset)) return here
        leg.valid = true
        leg.hit.set(hit.point)
        leg.targetNormal.set(hit.normal).also { if (it.lengthSquared() < 1e-6f) it.set(0f, 1f, 0f) else it.normalize() }
        leg.targetOffset = ahead
        return true
    }

    /** The rate crosses 0..1 in [rampSeconds]. */
    fun weightStep(current: Float, target: Float, dt: Float, rampSeconds: Float): Float {
        if (rampSeconds <= 0f) return target
        val step = dt / rampSeconds
        return if (target > current) minOf(target, current + step) else maxOf(target, current - step)
    }

    /** 1 up to [activeBelowSpeed] (m/s), easing to 0 over the next [fade] m/s. */
    fun speedFactor(speed: Float, activeBelowSpeed: Float, fade: Float): Float {
        if (speed <= activeBelowSpeed) return 1f
        if (fade <= 0f) return 0f
        val t = ((speed - activeBelowSpeed) / fade).coerceIn(0f, 1f)
        return 1f - t * t * (3f - 2f * t)
    }

    /** Time constant [seconds]; 0 snaps. */
    fun smooth(current: Float, target: Float, dt: Float, seconds: Float): Float {
        if (seconds <= 0f) return target
        return current + (target - current) * (1f - exp(-dt / seconds))
    }

    /** Time constant [seconds]; 0 snaps. Stays unit length. */
    fun smoothNormal(current: Vector3f, target: Vector3fc, dt: Float, seconds: Float): Vector3f {
        if (seconds <= 0f) return current.set(target)
        val k = 1f - exp(-dt / seconds)
        current.lerp(target, k)
        return if (current.lengthSquared() < 1e-6f) current.set(target) else current.normalize()
    }

    /**
     * Never raises the pelvis: the body already stands on the higher ground. [maxDrop] (m) caps it so walking down
     * stairs does not bob the body by a whole riser; the lower leg stretches the rest of the way.
     */
    fun hipDrop(offsets: List<Float>, amount: Float, maxDrop: Float = Float.MAX_VALUE): Float =
        maxOf(-maxDrop.coerceAtLeast(0f), minOf(0f, offsets.minOrNull() ?: 0f) * amount.coerceIn(0f, 1f))
}

object FootIkLegs {

    /**
     * An exact bone name wins; else a [HumanoidBone] slot name, or a name that maps to a slot (older configs' prefixed
     * names, which the importer strips), takes the first rig bone in that slot.
     */
    fun boneName(skeleton: Skeleton, name: String): String? {
        skeleton.getBoneByName(name)?.let { return it.name }
        val slot = HumanoidBone.entries.firstOrNull { it.name == name } ?: HumanoidBone.fromName(name) ?: return null
        return skeleton.getAllBones().firstOrNull { HumanoidBone.fromName(it.name) == slot }?.name
    }

    fun resolve(leg: LegIk, skeleton: Skeleton): LegIk? {
        val root = boneName(skeleton, leg.rootBone) ?: return null
        val mid = boneName(skeleton, leg.midBone) ?: return null
        val end = boneName(skeleton, leg.endBone) ?: return null
        return LegIk(root, mid, end)
    }
}

/**
 * [bind] re-registers the constraints when the legs, the pelvis bone or the skeleton change (live inspector edits);
 * a leg whose bones the rig lacks gets no constraint and is reported once per binding.
 */
class FootIkBinder {

    /** Null for a leg that did not resolve. */
    val legs = ArrayList<TwoBoneIkConstraint?>()

    /** Parallel to [legs]. */
    val deck = ArrayList<TwoBoneIkConstraint?>()
    var pelvis: BoneOffsetConstraint? = null
        private set

    /** Lowers the pelvis so that both feet reach a tilted deck. */
    var deckPelvis: BoneOffsetConstraint? = null
        private set

    private var clip: Array<Matrix4f>? = null
    private var boundLegs: List<LegIk>? = null
    private var boundPelvis: String? = null
    private var boundSkeleton: Skeleton? = null

    fun bind(rig: IkRig, skeleton: Skeleton, legConfig: List<LegIk>, pelvisBone: String, state: MutableList<FootIkLeg>): Boolean {
        if (boundLegs == legConfig && boundPelvis == pelvisBone && boundSkeleton === skeleton) return false
        detach(rig)
        boundLegs = legConfig.map { it.copy() }
        boundPelvis = pelvisBone
        boundSkeleton = skeleton
        state.clear()
        legConfig.forEach { leg ->
            val resolved = FootIkLegs.resolve(leg, skeleton)
            if (resolved == null) {
                logger.warning("Foot IK: leg ${leg.rootBone} > ${leg.midBone} > ${leg.endBone} not found in the rig; that foot is not planted")
            }
            val bound = stateOf(resolved, skeleton).also { state += it }
            legs += resolved?.let { rig.addTwoBone(standing(it, bound.lift)) }
        }
        state.forEach { leg ->
            deck += leg.resolved?.let {
                rig.addTwoBone(TwoBoneIkConstraint(it.rootBone, it.midBone, it.endBone, space = IkSpace.MODEL, relative = false, softness = LEG_SOFTNESS))
                    .apply { endUp = DeckFeet.soleUp(skeleton, it.endBone) }
            }
        }
        FootIkLegs.boneName(skeleton, pelvisBone)?.let { bindPelvis(rig, it) }
        return true
    }

    private fun standing(leg: LegIk, lift: LegLift?) = TwoBoneIkConstraint(
        leg.rootBone, leg.midBone, leg.endBone,
        space = IkSpace.WORLD, relative = true, softness = LEG_SOFTNESS,
    ).apply { bend = lift?.let { it::kneeAt } }

    private fun bindPelvis(rig: IkRig, bone: String) {
        pelvis = rig.addBoneOffset(BoneOffsetConstraint(bone, space = IkSpace.WORLD))
        deckPelvis = rig.addBoneOffset(BoneOffsetConstraint(bone, space = IkSpace.MODEL))
    }

    private fun stateOf(resolved: LegIk?, skeleton: Skeleton) = FootIkLeg().also {
        if (resolved == null) return@also
        it.resolved = resolved
        it.ankleHeight = DeckFeet.ankleHeight(skeleton, resolved.endBone)
        it.lift = LegLift(skeleton, resolved)
    }

    /**
     * Before the feet are lifted without any other IK: an animation that is paused goes back to these [locals] in the
     * next frame, so a lift is not taken for a part of the clip.
     */
    internal fun keepClip(rig: IkRig, locals: Array<Matrix4f>) {
        if (rig.basePose != null) return
        val kept = clip?.takeIf { it.size == locals.size } ?: Array(locals.size) { Matrix4f() }.also { clip = it }
        for (i in locals.indices) kept[i].set(locals[i])
        rig.basePose = kept
    }

    fun detach(rig: IkRig) {
        legs.forEach { c -> if (c != null) rig.twoBone.remove(c) }
        legs.clear()
        deck.forEach { c -> if (c != null) rig.twoBone.remove(c) }
        deck.clear()
        pelvis?.let { rig.boneOffsets.remove(it) }
        pelvis = null
        deckPelvis?.let { rig.boneOffsets.remove(it) }
        deckPelvis = null
        boundLegs = null
        boundPelvis = null
        boundSkeleton = null
    }

    companion object {
        private val logger: Logger = Logger.getLogger("FootIk")

        /** A goal past the last 5% of the leg's reach leaves the knee slightly bent instead of locking the leg straight. */
        const val LEG_SOFTNESS = 0.05f
    }
}

/**
 * Colours: probe grey, ground green (red when unusable), target yellow, landing lookahead cyan, solved leg white,
 * pelvis drop blue. [locals] is the post-IK local pose.
 */
object FootIkDebugDraw {
    val PROBE = Vector3f(0.5f, 0.5f, 0.5f)
    val HIT = Vector3f(0.2f, 1f, 0.2f)
    val MISS = Vector3f(1f, 0.2f, 0.2f)
    val TARGET = Vector3f(1f, 0.9f, 0.1f)
    val LEG = Vector3f(1f, 1f, 1f)
    val PELVIS = Vector3f(0.3f, 0.5f, 1f)
    val LANDING = Vector3f(0.2f, 0.9f, 1f)
    const val CROSS_SIZE = 0.06f

    fun collect(
        ik: FootIkComponent,
        skeleton: Skeleton,
        locals: Array<Matrix4f>,
        modelToWorld: Matrix4f,
        sink: IkDebugSink,
    ) {
        val parents = IkPass.parentsOf(skeleton)
        fun bonePos(name: String): Vector3f? {
            val index = skeleton.getBoneByName(name)?.index ?: return null
            if (index !in locals.indices) return null
            return modelToWorld.transformPosition(IkSolvers.globalOf(parents, locals, index).getTranslation(Vector3f()))
        }
        for (leg in ik.legStates) {
            val bones = leg.resolved ?: continue
            sink.line(leg.probeFrom, leg.probeTo, PROBE)
            if (leg.valid) cross(leg.hit, HIT, sink) else cross(leg.probeTo, MISS, sink)
            cross(Vector3f(leg.foot).add(0f, leg.offset, 0f), TARGET, sink)
            if (leg.swinging) sink.line(Vector3f(leg.foot), Vector3f(leg.landing), LANDING)
            val a = bonePos(bones.rootBone) ?: continue
            val b = bonePos(bones.midBone) ?: continue
            val e = bonePos(bones.endBone) ?: continue
            sink.line(a, b, LEG)
            sink.line(b, e, LEG)
        }
        ik.resolvedPelvis?.let(::bonePos)?.let { p -> sink.line(Vector3f(p).sub(0f, ik.pelvisOffset, 0f), p, PELVIS) }
    }

    private fun cross(p: Vector3f, color: Vector3f, sink: IkDebugSink) {
        val s = CROSS_SIZE
        sink.line(Vector3f(p).sub(s, 0f, 0f), Vector3f(p).add(s, 0f, 0f), color)
        sink.line(Vector3f(p).sub(0f, s, 0f), Vector3f(p).add(0f, s, 0f), color)
        sink.line(Vector3f(p).sub(0f, 0f, s), Vector3f(p).add(0f, 0f, s), color)
    }
}
