package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.animation.MotionWarp
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ClimbKind
import com.pafoid.skate.engine.ecs.components.ClimbableComponent
import com.pafoid.skate.engine.ecs.components.Range
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.STANDARD_GRAVITY
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.PhysicsHit
import kotlinx.serialization.Serializable
import org.joml.Vector3f
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Monkey bars and swing bars. Lengths in metres, speeds in m/s, angles in radians. */
@Serializable
data class OverheadTuning(
    /** Hands above the feet while hanging, arms up. */
    @field:Range(min = 0.5) var handReach: Float = 2.1f,
    /** How far from the hands a bar is caught in the air. */
    @field:Range(min = 0.05) var catchReach: Float = 0.6f,
    @field:Range(min = 0.0) var barsSpeed: Float = 2.4f,
    /** Between the end of some bars and the next ones he reaches across to. */
    @field:Range(min = 0.0) var barsGap: Float = 0.6f,
    /** From the end of the bars to a floor he steps off onto. */
    @field:Range(min = 0.0) var stepOffReach: Float = 1.2f,
    /** Angular acceleration the stick adds to a swing, in rad/s². */
    @field:Range(min = 0.0) var swingPump: Float = 5f,
    /** Share of the swing's angular speed lost per second. */
    @field:Range(min = 0.0, max = 5.0) var swingDamping: Float = 0.25f,
    @field:Range(min = 0.1, max = 3.0) var swingMaxAngle: Float = 1.7f,
    /** Added along the release velocity when jumping off a swing. */
    @field:Range(min = 0.0) var releaseBoost: Float = 1.5f,
    @field:Range(min = 0.0) var releaseUp: Float = 2.5f,
    /** A good swing let go in front of the bar lands at least this far from it, without the stick. */
    @field:Range(min = 0.0) var releaseNear: Float = 5f,
    /** However hard the swing, it lands nearer than this. */
    @field:Range(min = 0.0) var releaseFar: Float = 7f,
    /** Degrees: the steepest he flies off. */
    @field:Range(min = 0.0, max = 80.0) var releaseMaxRise: Float = 35f,
)

/**
 * Hands on a bar at [hands]. BARS: the hands move along the bars. SWING: the body turns about [hands] in the vertical
 * plane through [along] by [angle] (0 hangs straight down, + swings toward [along]).
 */
class BarHold(val kind: ClimbKind, hands: Vector3f, along: Vector3f, obstacle: GameObject?) {
    /** The bar the hands are on now. */
    var obstacle: GameObject? = obstacle
        internal set

    val hands = Vector3f(hands)
    val along: Vector3f = Vector3f(along).setComponent(1, 0f).let {
        if (it.lengthSquared() < 1e-8f) it.set(0f, 0f, 1f) else it.normalize()
    }

    /** While he reaches across to the next bars. */
    var gap: BarGap? = null
        internal set

    var angle = 0f
    var rate = 0f

    val yaw: Float get() = MotionMath.yawOfDirection(along)

    /** Where that hand holds, [spread] metres to its side: across a gap the right one goes first. */
    fun hand(left: Boolean, spread: Float): Vector3f {
        val at = gap?.hand(left) ?: Vector3f(hands)
        return at.fma(if (left) -spread else spread, LedgePlanner.rightOf(along))
    }

    fun feet(reach: Float, out: Vector3f = Vector3f()): Vector3f =
        out.set(hands).fma(sin(angle) * reach, along).sub(0f, cos(angle) * reach, 0f)

    /** The feet's velocity on the swing. */
    fun swingVelocity(reach: Float, out: Vector3f = Vector3f()): Vector3f =
        out.set(along).mul(cos(angle) * rate * reach).add(0f, sin(angle) * rate * reach, 0f)
}

/** From the last place on the bars he leaves to the first on the next ones. */
class BarGap(val from: Vector3f, val to: Vector3f) {
    /** 0..1 */
    var done = 0f
        private set

    fun advance(metres: Float): Vector3f {
        done = (done + metres / from.distance(to).coerceAtLeast(MIN_LENGTH)).coerceAtMost(1f)
        return Vector3f(from).lerp(to, done)
    }

    internal fun hand(left: Boolean): Vector3f {
        val reached = if (left) (done - 1f + HAND_SHARE) / HAND_SHARE else done / HAND_SHARE
        return Vector3f(from).lerp(to, MotionWarp.ease(reached))
    }

    private companion object {
        const val MIN_LENGTH = 1e-3f

        /** Of the way: how long each hand takes. */
        const val HAND_SHARE = 0.65f
    }
}

/** Pure over [Probe], so a fake world tests it. */
object OverheadPlanner {

    /**
     * A bar straight above the hands within [OverheadTuning.catchReach], else one ahead of them. A swing caught on the
     * way keeps the run-up: [speed] along [forward] starts it swinging.
     */
    fun find(feet: Vector3f, forward: Vector3f, speed: Float, t: OverheadTuning, probe: Probe): BarHold? {
        val dir = Vector3f(forward).setComponent(1, 0f)
        if (dir.lengthSquared() < 1e-8f) return null
        dir.normalize()
        val hands = Vector3f(feet).add(0f, t.handReach, 0f)
        val hit = barAbove(hands, t.catchReach, probe) ?: barAhead(hands, dir, t.catchReach, probe)
        return hit?.let { hold(it, feet, dir, speed, t) }
    }

    private fun barAbove(hands: Vector3f, reach: Float, probe: Probe): PhysicsHit? =
        probe.ray(Vector3f(hands).sub(0f, reach, 0f), Vector3f(hands).add(0f, reach, 0f))
            ?.takeIf { overheadOf(it.gameObject) != null }

    private fun barAhead(hands: Vector3f, dir: Vector3f, reach: Float, probe: Probe): PhysicsHit? =
        AHEAD_HEIGHTS.asSequence().mapNotNull { dy ->
            val from = Vector3f(hands).add(0f, dy, 0f)
            probe.ray(from, Vector3f(from).fma(reach, dir))
        }.firstOrNull { overheadOf(it.gameObject) != null }

    private fun hold(hit: PhysicsHit, feet: Vector3f, dir: Vector3f, speed: Float, t: OverheadTuning): BarHold {
        val hold = BarHold(overheadOf(hit.gameObject) ?: ClimbKind.BARS, hit.point, dir, hit.gameObject)
        if (hold.kind == ClimbKind.SWING) {
            val rel = Vector3f(feet).sub(hold.hands)
            hold.angle = atan2(rel.dot(hold.along), -rel.y).coerceIn(-t.swingMaxAngle, t.swingMaxAngle)
            hold.rate = speed.coerceAtLeast(0f) / t.handReach
        }
        return hold
    }

    /** The bars' underside over [hands], null when the bars do not reach. */
    fun barsAt(hands: Vector3f, probe: Probe): PhysicsHit? {
        val hit = probe.ray(Vector3f(hands).sub(0f, BAR_PROBE, 0f), Vector3f(hands).add(0f, BAR_PROBE, 0f))
        return hit?.takeIf { overheadOf(it.gameObject) == ClimbKind.BARS }
    }

    /** The nearest bars ahead of [hands] across a gap of at most [OverheadTuning.barsGap]. */
    fun barsAcross(hands: Vector3f, way: Vector3f, t: OverheadTuning, probe: Probe): PhysicsHit? {
        val steps = (t.barsGap / GAP_STEP + ROUNDING).toInt() + 1
        return (1..steps).firstNotNullOfOrNull { barsAt(Vector3f(hands).fma(it * GAP_STEP, way), probe) }
    }

    /**
     * Slanting off the side of the bars, he keeps along them: the next place for the hands, null where the bars end
     * ahead of him.
     */
    fun alongSide(hands: Vector3f, way: Vector3f, metres: Float, probe: Probe): PhysicsHit? =
        listOf(-SIDE_TURN, SIDE_TURN).firstNotNullOfOrNull { turn ->
            barsAt(Vector3f(way).rotateY(turn).mul(metres).add(hands), probe)
        }

    /**
     * One pendulum step: gravity, the stick's [push] (-1..1 along the swing), damping; slowed down to a stop at the
     * max angle. The stick only pumps along the swing's motion and fades out toward the horizontal, so it never holds
     * the body up.
     */
    fun swing(hold: BarHold, push: Float, t: OverheadTuning, dt: Float, gravity: Float = STANDARD_GRAVITY) {
        val p = push.coerceIn(-1f, 1f)
        val drive = if (p * hold.rate >= 0f) t.swingPump * p * cos(hold.angle).coerceAtLeast(0f) else 0f
        val accel = -(gravity / t.handReach) * sin(hold.angle) + drive
        hold.rate = (hold.rate + accel * dt) * (1f - t.swingDamping * dt).coerceIn(0f, 1f)
        val room = if (hold.rate > 0f) t.swingMaxAngle - hold.angle else t.swingMaxAngle + hold.angle
        val most = sqrt(2f * MAX_BRAKE * room.coerceAtLeast(0f))
        hold.rate = hold.rate.coerceIn(-most, most)
        hold.angle += hold.rate * dt
        if (hold.angle > t.swingMaxAngle || hold.angle < -t.swingMaxAngle) {
            hold.angle = hold.angle.coerceIn(-t.swingMaxAngle, t.swingMaxAngle)
            hold.rate = 0f
        }
    }

    internal fun overheadOf(go: GameObject?): ClimbKind? =
        go?.getComponent<ClimbableComponent>()?.takeIf { it.enabled && it.kind in OVERHEAD }?.kind

    private val OVERHEAD = setOf(ClimbKind.BARS, ClimbKind.SWING)

    /** Three rays, so a thin bar is not missed between two frames of a jump. */
    private val AHEAD_HEIGHTS = floatArrayOf(0f, -0.2f, 0.2f).toList()
    private const val BAR_PROBE = 0.3f
    private const val GAP_STEP = 0.05f
    private const val ROUNDING = 0.01f

    /** Radians: the end of the bars may be this far off square to him, and is still their end. */
    private const val SIDE_TURN = 0.87f

    /** rad/s². */
    private const val MAX_BRAKE = 25f
}
