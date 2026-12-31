package com.pafoid.skate.engine.gameplay.skate.player
import com.pafoid.skate.engine.gameplay.Flick
import com.pafoid.skate.engine.gameplay.FlickProfile
import com.pafoid.skate.engine.gameplay.skate.skateboard.PreferredStance
import kotlinx.serialization.Serializable
import org.joml.Quaternionf
import kotlin.math.PI
import kotlin.math.abs

/**
 * Flips spin the board around its long axis, shove-its around the vertical. A pop shove-it scoops the tail behind the
 * rider, a frontside one in front.
 */
enum class TrickType(val nameKey: String) {
    OLLIE("trick.ollie"),
    KICKFLIP("trick.kickflip"),
    HEELFLIP("trick.heelflip"),
    SHOVE_IT("trick.shoveit"),
    THREE_SIXTY_SHOVE_IT("trick.360shoveit"),
    FRONTSIDE_SHOVE_IT("trick.fs_shoveit"),
    FRONTSIDE_THREE_SIXTY_SHOVE_IT("trick.fs_360shoveit"),
}

@Serializable
data class TrickTuning(
    /** Landing earlier is a bail. */
    var flipSec: Float = 0.4f,
    /** 180°. */
    var shoveItSec: Float = 0.3f,
    var threeSixtyShoveItSec: Float = 0.5f,
    /** Steering stick held past this at the pop starts a body spin. */
    var spinStickThreshold: Float = 0.5f,
    /** rad/s; about a 360 in a full ollie. */
    var spinTurnRate: Float = 8f,
    /** On grind entry: 5-0 / nosegrind; on a manual: nose manual. */
    var leanThreshold: Float = 0.5f,
    /** Degrees across the travel when it locks on a rail. */
    var boardslideMinDeg: Float = 45f,
    /** On every pop: the tail snaps, the nose comes up and the board rises. */
    var popFlick: FlickProfile = DEFAULT_POP_FLICK.copy(),
    /** Through a flip or shove-it; its snap times the spin. A duration of 0 lasts the trick's own time. */
    var trickFlick: FlickProfile = DEFAULT_TRICK_FLICK.copy(),
    /** Meters the feet rise off the deck mid-flip, so the board turns under them. */
    var flipFootLift: Float = 0.2f,
    /** Meters the feet rise off the deck mid-shove-it. */
    var shoveItFootLift: Float = 0.1f,
    /** Meters the front foot flicks out past the deck's edge at the start of a flip. */
    var flipFlick: Float = 0.15f,
    /** Meters the hips sink while the trick stick is pulled fully back. */
    var crouchDepth: Float = 0.25f,
) {
    /** 0 for an ollie. */
    fun duration(trick: TrickType): Float = when (trick) {
        TrickType.OLLIE -> 0f
        TrickType.KICKFLIP, TrickType.HEELFLIP -> flipSec
        TrickType.SHOVE_IT, TrickType.FRONTSIDE_SHOVE_IT -> shoveItSec
        TrickType.THREE_SIXTY_SHOVE_IT, TrickType.FRONTSIDE_THREE_SIXTY_SHOVE_IT -> threeSixtyShoveItSec
    }

    /** The flicks are copied too. */
    fun deepCopy(): TrickTuning = copy(popFlick = popFlick.copy(), trickFlick = trickFlick.copy())
}

val DEFAULT_POP_FLICK = FlickProfile(durationSec = 0.35f, peak = 0.25f, lift = 0.12f, pitchDeg = 22f)
val DEFAULT_TRICK_FLICK = FlickProfile(durationSec = 0f, peak = 0.45f, snap = 2f, lift = 0.15f)

/** Picked by the lean on entry, or how the board sits on the rail. */
enum class GrindType(val nameKey: String) {
    FIFTY_FIFTY("trick.5050"),
    FIVE_O("trick.5_0"),
    NOSEGRIND("trick.nosegrind"),
    BOARDSLIDE("trick.boardslide");

    companion object {
        /** [lean] + = forward; [acrossDeg] is the board's angle to its travel. */
        fun of(lean: Float, acrossDeg: Float, tuning: TrickTuning): GrindType = when {
            acrossDeg >= tuning.boardslideMinDeg && acrossDeg <= 180f - tuning.boardslideMinDeg -> BOARDSLIDE
            lean <= -tuning.leanThreshold -> FIVE_O
            lean >= tuning.leanThreshold -> NOSEGRIND
            else -> FIFTY_FIFTY
        }
    }
}

enum class ManualType(val nameKey: String) {
    MANUAL("trick.manual"),
    NOSE_MANUAL("trick.nosemanual"),
}

enum class SpinSide(val nameKey: String) { FRONTSIDE("trick.fs"), BACKSIDE("trick.bs") }

/** [degrees] is a multiple of 180. */
data class BodySpin(val side: SpinSide, val degrees: Int) {
    companion object {
        /** To the nearest 180° (null under 90°). Turning right is backside for a regular rider and frontside for a goofy one. */
        fun of(turnRad: Float, stance: PreferredStance): BodySpin? {
            val deg = Math.toDegrees(turnRad.toDouble())
            val halves = Math.round(abs(deg) / 180.0).toInt()
            if (halves == 0) return null
            val right = deg < 0
            val frontside = right == (stance == PreferredStance.GOOFY)
            return BodySpin(if (frontside) SpinSide.FRONTSIDE else SpinSide.BACKSIDE, halves * 180)
        }
    }
}

/** Board frame (+Z = nose); [progress] 0 at the pop, 1 caught. */
object TrickSpin {
    /** For a regular rider: a kickflip turns the toe side up, a heelflip the other way. */
    fun of(trick: TrickType, progress: Float, out: Quaternionf = Quaternionf(), snap: Float = 1f): Quaternionf {
        val p = Flick.timing(snap, progress)
        val turn = (2 * PI).toFloat()
        return when (trick) {
            TrickType.OLLIE -> out.identity()
            TrickType.KICKFLIP -> out.rotationZ(-turn * p)
            TrickType.HEELFLIP -> out.rotationZ(turn * p)
            TrickType.SHOVE_IT -> out.rotationY(-turn / 2f * p)
            TrickType.THREE_SIXTY_SHOVE_IT -> out.rotationY(-turn * p)
            TrickType.FRONTSIDE_SHOVE_IT -> out.rotationY(turn / 2f * p)
            TrickType.FRONTSIDE_THREE_SIXTY_SHOVE_IT -> out.rotationY(turn * p)
        }
    }
}
