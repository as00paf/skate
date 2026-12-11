package com.pafoid.skate.engine.gameplay.ik

import com.pafoid.skate.engine.animation.ik.BoneOffsetConstraint
import com.pafoid.skate.engine.animation.ik.IkDebugSink
import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.animation.ik.IkRig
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
import java.util.logging.Logger
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt
import org.joml.Vector3fc

/**
 * One leg: its three bones. A bone is a [HumanoidBone] slot name (`LEFT_UPPER_LEG`), resolved per rig, or a raw bone
 * name (see [FootIkLegs.resolve]). Mutable so the inspector edits it in place.
 */
@Serializable
data class LegIk(
    var rootBone: String = "",
    var midBone: String = "",
    var endBone: String = "",
) {
    companion object {
        /** Both legs of any humanoid rig (a new list each call: components edit theirs in place). */
        fun humanoid(): MutableList<LegIk> = mutableListOf(
            LegIk(HumanoidBone.LEFT_UPPER_LEG.name, HumanoidBone.LEFT_LOWER_LEG.name, HumanoidBone.LEFT_FOOT.name),
            LegIk(HumanoidBone.RIGHT_UPPER_LEG.name, HumanoidBone.RIGHT_LOWER_LEG.name, HumanoidBone.RIGHT_FOOT.name),
        )
    }
}

/**
 * Runtime state of one leg (GPL-40g): where the animated foot was, the probe under it, and the vertical offset that
 * lifts or lowers the foot onto the ground. Shown read-only in the inspector and drawn by the debug view.
 */
class FootIkLeg {
    /** The leg's bones on the rig; null when the rig lacks one (that foot is not planted). */
    var resolved: LegIk? = null

    /** Animated foot position (world) the probe was cast under. */
    val foot = Vector3f()
    val probeFrom = Vector3f()
    val probeTo = Vector3f()

    /** Ground point under the foot; meaningful only when [valid]. */
    val hit = Vector3f()

    /** False when no usable ground was found under the foot (none, or farther than `maxReach`). */
    var valid = false

    /** Ground normal under the foot (world); meaningful only when [valid]. */
    val targetNormal = Vector3f(WORLD_UP)

    /** Surface normal the foot rolls to, smoothed (world). */
    val normal = Vector3f(WORLD_UP)

    /** Ground height under the foot minus the character's floor; the target the [offset] eases toward. */
    var targetOffset = 0f

    /** Vertical shift applied to the animated foot (meters), smoothed. */
    var offset = 0f

    /** Weight of this leg's constraint, ramped. */
    var weight = 0f

    /** Weight of this leg's deck-lock constraint, ramped. */
    var deckWeight = 0f

    /** Height of the foot bone above the model origin in the bind pose, in the model's units: the sole to ankle gap. */
    var ankleHeight = 0f

    /** Where the deck lock puts the foot bone (world); meaningful while [deckWeight] > 0. */
    val deckGoal = Vector3f()

    /** Where the push foot is planted on the ground (world); meaningful while [pushHeld]. */
    val pushGround = Vector3f()

    /** True while the push foot holds its planted spot (ANI-42). */
    var pushHeld = false

    /** The animated foot at the last probe (world), for its velocity; meaningful while [hasPrevFoot]. */
    val prevFoot = Vector3f()
    var hasPrevFoot = false

    /** True while the foot swings (moves faster than `swingSpeed`): it is placed where it will land (GPL-54). */
    var swinging = false

    /** Where the swinging foot will land (world), probed ahead of it; meaningful while [swinging]. */
    val landing = Vector3f()
}

/**
 * The math of foot IK (GPL-40g). The foot keeps the animation's motion: its target is the animated foot shifted up or
 * down by the difference between the ground under it and the character's floor (the model origin), so on flat ground
 * the pose is unchanged and a walk cycle is never pinned in place.
 */
object FootPlacement {

    /**
     * Probes the ground under [foot] (world, animated) from [floorY] + [probeUp] down to [floorY] - [probeDown], fills
     * [leg]'s probe, hit, [FootIkLeg.valid] and [FootIkLeg.targetOffset]. Ground farther than [maxReach] from the floor
     * does not count.
     */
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
        val offset = hit?.let { it.point.y - floorY }
        leg.valid = offset != null && abs(offset) <= maxReach
        if (leg.valid) {
            leg.hit.set(hit!!.point)
            leg.targetNormal.set(hit.normal).also { if (it.lengthSquared() < 1e-6f) it.set(0f, 1f, 0f) else it.normalize() }
            leg.targetOffset = offset!!
        }
        return leg.valid
    }

    /**
     * Where a swinging foot lands (GPL-54, ANI-33 §4.5): [foot] moved along its horizontal [velocity] for [seconds],
     * at most [maxDistance], into [out]. Returns false (and [out] = [foot]) when the foot is planted (horizontal speed
     * up to [swingSpeed]) or the lookahead is off.
     */
    fun landingPoint(foot: Vector3f, velocity: Vector3f, seconds: Float, maxDistance: Float, swingSpeed: Float, out: Vector3f): Boolean {
        out.set(foot)
        val speed = sqrt(velocity.x * velocity.x + velocity.z * velocity.z)
        if (seconds <= 0f || maxDistance <= 0f || speed <= swingSpeed) return false
        val distance = minOf(speed * seconds, maxDistance)
        out.add(velocity.x / speed * distance, 0f, velocity.z / speed * distance)
        return true
    }

    /**
     * The speed above which a foot counts as swinging (ANI-50): [swingSpeed], or the body's [bodySpeed] when faster.
     * A walking character's planted foot moves at most as fast as the body (exactly 0 when the clip's stride matches
     * the body speed, slower otherwise); its swinging foot moves faster.
     */
    fun swingThreshold(swingSpeed: Float, bodySpeed: Float): Float = maxOf(swingSpeed, bodySpeed)

    /**
     * Probes a foot like [probe], and for a swinging one also the ground where it lands ([landing]): the foot goes to
     * the higher of the two, so on stairs going up it rises to the next tread before it gets there and does not catch
     * the step's nose; going down it keeps the tread it is over until it passes the edge.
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

    /** Moves [current] toward [target] at a rate that crosses 0..1 in [rampSeconds]. */
    fun weightStep(current: Float, target: Float, dt: Float, rampSeconds: Float): Float {
        if (rampSeconds <= 0f) return target
        val step = dt / rampSeconds
        return if (target > current) minOf(target, current + step) else maxOf(target, current - step)
    }

    /**
     * How much IK applies at [speed] (m/s): 1 up to [activeBelowSpeed], easing to 0 over the next [fade] m/s, so a
     * walking or running character plays its clip as authored.
     */
    fun speedFactor(speed: Float, activeBelowSpeed: Float, fade: Float): Float {
        if (speed <= activeBelowSpeed) return 1f
        if (fade <= 0f) return 0f
        val t = ((speed - activeBelowSpeed) / fade).coerceIn(0f, 1f)
        return 1f - t * t * (3f - 2f * t)
    }

    /** Exponential ease of [current] toward [target] with time constant [seconds] (0: snap). */
    fun smooth(current: Float, target: Float, dt: Float, seconds: Float): Float {
        if (seconds <= 0f) return target
        return current + (target - current) * (1f - exp(-dt / seconds))
    }

    /** Eases the unit vector [current] toward [target] with time constant [seconds] (0: snap); stays unit length. */
    fun smoothNormal(current: Vector3f, target: Vector3fc, dt: Float, seconds: Float): Vector3f {
        if (seconds <= 0f) return current.set(target)
        val k = 1f - exp(-dt / seconds)
        current.lerp(target, k)
        return if (current.lengthSquared() < 1e-6f) current.set(target) else current.normalize()
    }

    /**
     * How far the pelvis goes down: the lowest leg's offset when it is below the floor, times [amount] (0..1), so that
     * leg reaches its ground without over-stretching. Never raises the pelvis (the body already stands on the higher
     * ground). [maxDrop] (m) caps it, so walking down stairs does not bob the body by a whole riser each step (GPL-54);
     * the lower leg stretches the rest of the way.
     */
    fun hipDrop(offsets: List<Float>, amount: Float, maxDrop: Float = Float.MAX_VALUE): Float =
        maxOf(-maxDrop.coerceAtLeast(0f), minOf(0f, offsets.minOrNull() ?: 0f) * amount.coerceIn(0f, 1f))
}

/** Binds [LegIk] bone names to a rig (GPL-38, ANI-28 F1). */
object FootIkLegs {

    /**
     * The rig's bone for [name]: the bone with that exact name; else, for a [HumanoidBone] slot name or a name that
     * maps to a slot (`mixamorig9_LeftUpLeg` from older configs, whose prefix the importer strips), the first rig bone
     * in that slot. Null when the rig has none.
     */
    fun boneName(skeleton: Skeleton, name: String): String? {
        skeleton.getBoneByName(name)?.let { return it.name }
        val slot = HumanoidBone.entries.firstOrNull { it.name == name } ?: HumanoidBone.fromName(name) ?: return null
        return skeleton.getAllBones().firstOrNull { HumanoidBone.fromName(it.name) == slot }?.name
    }

    /** [leg] with its three bones resolved on [skeleton], or null when any is missing. */
    fun resolve(leg: LegIk, skeleton: Skeleton): LegIk? {
        val root = boneName(skeleton, leg.rootBone) ?: return null
        val mid = boneName(skeleton, leg.midBone) ?: return null
        val end = boneName(skeleton, leg.endBone) ?: return null
        return LegIk(root, mid, end)
    }
}

/**
 * Owns a character's foot IK constraints on its [IkRig]: one relative two-bone constraint per leg and one pelvis
 * offset. [bind] (re)registers them when the legs, the pelvis bone or the skeleton change (live inspector edits); a
 * leg whose bones the rig lacks gets no constraint and is reported once per binding.
 */
class FootIkBinder {

    /** One per bound leg, null for a leg that did not resolve. */
    val legs = ArrayList<TwoBoneIkConstraint?>()

    /** The deck-lock constraint of each leg (absolute targets on the mount's deck), parallel to [legs]. */
    val deck = ArrayList<TwoBoneIkConstraint?>()
    var pelvis: BoneOffsetConstraint? = null
        private set

    private var boundLegs: List<LegIk>? = null
    private var boundPelvis: String? = null
    private var boundSkeleton: Skeleton? = null

    /** Registers the constraints for [legConfig] and [pelvisBone] on [rig] unless already bound to the same setup. */
    fun bind(rig: IkRig, skeleton: Skeleton, legConfig: List<LegIk>, pelvisBone: String, state: MutableList<FootIkLeg>): Boolean {
        if (boundLegs == legConfig && boundPelvis == pelvisBone && boundSkeleton === skeleton) return false
        detach(rig)
        // A copy: the inspector edits the component's legs in place, and an edit must rebind.
        boundLegs = legConfig.map { it.copy() }
        boundPelvis = pelvisBone
        boundSkeleton = skeleton
        state.clear()
        legConfig.forEach { leg ->
            val resolved = FootIkLegs.resolve(leg, skeleton)
            if (resolved == null) {
                logger.warning("Foot IK: leg ${leg.rootBone} > ${leg.midBone} > ${leg.endBone} not found in the rig; that foot is not planted")
            }
            state += FootIkLeg().also { it.resolved = resolved; it.ankleHeight = resolved?.let { r -> DeckFeet.ankleHeight(skeleton, r.endBone) } ?: 0f }
            legs += resolved?.let {
                rig.addTwoBone(TwoBoneIkConstraint(it.rootBone, it.midBone, it.endBone, space = IkSpace.WORLD, relative = true, softness = LEG_SOFTNESS))
            }
        }
        // After the ground constraints, so those keep their indices. In the character's model space (ANI-59): the
        // goal is set after this frame's animation and solved on the next, when the rider has moved on with its board.
        state.forEach { leg ->
            deck += leg.resolved?.let {
                rig.addTwoBone(TwoBoneIkConstraint(it.rootBone, it.midBone, it.endBone, space = IkSpace.MODEL, relative = false, softness = LEG_SOFTNESS))
            }
        }
        pelvis = FootIkLegs.boneName(skeleton, pelvisBone)?.let { rig.addBoneOffset(BoneOffsetConstraint(it, space = IkSpace.WORLD)) }
        return true
    }

    /** Removes this binder's constraints from [rig]. */
    fun detach(rig: IkRig) {
        legs.forEach { c -> if (c != null) rig.twoBone.remove(c) }
        legs.clear()
        deck.forEach { c -> if (c != null) rig.twoBone.remove(c) }
        deck.clear()
        pelvis?.let { rig.boneOffsets.remove(it) }
        pelvis = null
        boundLegs = null
        boundPelvis = null
        boundSkeleton = null
    }

    companion object {
        private val logger: Logger = Logger.getLogger("FootIk")

        /**
         * Soft reach of the leg constraints (ANI-59, `IkSolvers.softReach`): a goal past the last 5% of the leg's
         * reach (the ground below a stair's riser, the push spot beside the board) leaves the knee slightly bent
         * instead of locking the leg straight.
         */
        const val LEG_SOFTNESS = 0.05f
    }
}

/**
 * The foot IK debug view (GPL-40g): each probe (grey), the ground under the foot (green, red when unusable), the foot
 * target (yellow), a swinging foot's landing lookahead (cyan), the solved leg (white) and the pelvis drop (blue). Pure: reads the component state and the final
 * pose. [locals] is the post-IK local pose; [modelToWorld] places the skeleton.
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
