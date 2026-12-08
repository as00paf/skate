package com.pafoid.skate.game.samples

import com.pafoid.skate.engine.animation.edit.ClipEditing
import com.pafoid.skate.engine.animation.edit.Reduction
import com.pafoid.skate.engine.animation.edit.RootMotionBake
import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.animation.edit.SkClip
import com.pafoid.skate.engine.animation.edit.SkIkCurve
import com.pafoid.skate.engine.animation.edit.SkWarpWindow
import com.pafoid.skate.engine.animation.edit.SkWeightKey
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton

/**
 * The Mixamo parkour clips (ANI-51): vaults, the free-hang ledge set (grab, hang, shimmy, climb up), drops and a
 * landing roll, authored as `.skanim` clips with warp windows and IK weight curves. They fill the traversal states the
 * free Quaternius editions could not (ANI-48).
 *
 * The raw FBX files are never committed (Mixamo terms): `tools/scripts/mixamo_parkour.sh` copies them from the
 * human's download folder into [BUILD_DIR] and runs `MixamoParkourBuildTest`, which writes the clips. Only the
 * authored clips ship.
 *
 * The clips are on the Mixamo rig James uses, so they play on him as they are (like the engine's walk). Their
 * authored hips movement is baked into the hips track (root motion, warping); the clip names hold the traversal
 * state names the Animator matches (`TraversalComponent.DEFAULT_ANIMATIONS`).
 */
object MixamoParkourClips {
    /** Where the authored clips are (engine files). */
    const val DIR = "engine:Animations/Parkour/Mixamo/"

    /** Where the build script copies the FBX downloads, relative to the project (git-ignored). */
    const val BUILD_DIR = "build/mixamo/parkour"

    /** Where the skate clips are (engine files): the skater's controller lists them. */
    const val SKATE_DIR = "engine:Animations/Skate/"

    /** The engine reference of [spec]'s authored clip. */
    fun reference(spec: Spec) = spec.dir + spec.file

    /**
     * One authored clip: [source] (the downloaded FBX file name), saved as [file]. [state] is the traversal state it
     * plays for (null: a move no state uses yet). Warp window ends and IK weight key times are fractions of the clip.
     */
    data class Spec(
        val source: String,
        val file: String,
        val state: String? = null,
        val loop: Boolean = false,
        /** The clip's name (what controllers and requests match); blank: the file name without extension. */
        val name: String = "",
        /** Bake the authored hips movement into the hips track; off, the clip plays in place (hips height kept). */
        val rootMotion: Boolean = true,
        val dir: String = DIR,
        /** The part of the source clip kept (fractions of it): cuts a lead-in or tail. */
        val keep: ClosedFloatingPointRange<Float> = 0f..1f,
        /** Start at the highest point of the source's hips path instead of [keep]'s start (a dive from its apex, ANI-55). */
        val fromApex: Boolean = false,
        val windows: List<SkWarpWindow> = emptyList(),
        /** IK chain name (the Parkour preset's) to its weight keys (fraction of the clip, weight). */
        val curves: Map<String, List<SkWeightKey>> = emptyMap(),
    )

    /** Window names gameplay sets targets for. */
    const val PLANT = "plant"
    const val LAND = "land"
    const val LEDGE = "ledge"
    const val TOP = "top"
    const val SIDE = "side"

    private const val LEFT_HAND = "Left hand"
    private const val RIGHT_HAND = "Right hand"
    private const val LEFT_FOOT = "Left foot"
    private const val RIGHT_FOOT = "Right foot"

    private fun keys(vararg k: Pair<Float, Float>) = k.map { (t, w) -> SkWeightKey(t, w) }
    private val HOLDING = keys(0f to 1f, 1f to 1f)
    private val FREE = keys(0f to 0f, 1f to 0f)

    private val VAULT_HANDS = keys(0f to 0f, 0.2f to 1f, 0.4f to 1f, 0.5f to 0f)
    private val GRABBING = keys(0f to 0f, 0.4f to 0f, 0.48f to 1f, 1f to 1f)

    /** Hands and feet on the wall (wall climbing, ladders). */
    private val ON_WALL = mapOf(LEFT_HAND to HOLDING, RIGHT_HAND to HOLDING, LEFT_FOOT to HOLDING, RIGHT_FOOT to HOLDING)

    /** Both hands on the ledge, the legs free (a free hang: the feet are off the wall). */
    private val HANGING = mapOf(LEFT_HAND to HOLDING, RIGHT_HAND to HOLDING, LEFT_FOOT to FREE, RIGHT_FOOT to FREE)

    val SPECS = listOf(
        // Run, plant the hands on the box, clear it, land (2.1 s, 5.8 m): the hips rise 0.65 m from 20 to 40 % and are
        // down again at 60 %. "plant" brings the hands onto the box top, "land" the feet onto the far side.
        Spec(
            "Vault.fbx", "parkour_vault.skanim", state = "VAULT",
            windows = listOf(SkWarpWindow(PLANT, 0f, 0.3f, vertical = true), SkWarpWindow(LAND, 0.3f, 0.6f, vertical = true)),
            curves = mapOf(LEFT_HAND to VAULT_HANDS, RIGHT_HAND to VAULT_HANDS),
        ),
        // A faster speed vault (1.2 s, 4 m): over the top at 20 to 30 %.
        Spec(
            "Vault2.fbx", "parkour_vault_2.skanim",
            windows = listOf(SkWarpWindow(PLANT, 0f, 0.2f, vertical = true), SkWarpWindow(LAND, 0.2f, 0.8f, vertical = true)),
            curves = mapOf(LEFT_HAND to keys(0f to 0f, 0.12f to 1f, 0.3f to 1f, 0.4f to 0f), RIGHT_HAND to keys(0f to 0f, 0.12f to 1f, 0.3f to 1f, 0.4f to 0f)),
        ),
        // A running jump up to a ledge 2 m ahead (2.5 s), caught at about 45 %, then a free hang: "ledge" puts the hands
        // on the edge.
        Spec(
            "Jump To Freehang.fbx", "parkour_ledge_grab.skanim", state = "GRAB",
            windows = listOf(SkWarpWindow(LEDGE, 0.2f, 0.45f, vertical = true)),
            curves = mapOf(LEFT_HAND to GRABBING, RIGHT_HAND to GRABBING,
                LEFT_FOOT to FREE, RIGHT_FOOT to FREE),
        ),
        Spec("Hanging Idle.fbx", "parkour_hang.skanim", state = "HANG", loop = true, curves = HANGING),
        // One hop sideways (2.1 s, 0.8 m; right is toward -X); "side" lands it on the next grip along the ledge.
        Spec("Free Hang Hop Right.fbx", "parkour_shimmy_right.skanim", state = "SHIMMY", loop = true,
            windows = listOf(SkWarpWindow(SIDE, 0f, 1f, yaw = false)), curves = HANGING),
        Spec("Free Hang Hop Left.fbx", "parkour_shimmy_left.skanim", state = "SHIMMY_LEFT", loop = true,
            windows = listOf(SkWarpWindow(SIDE, 0f, 1f, yaw = false)), curves = HANGING),
        // From a free hang onto the top (3.9 s): the hips rise 2 m and end 0.6 m in; "top" lands them on it. The hands
        // hold the edge until the push (60 %), the feet plant on the top at the end.
        Spec(
            "Freehang Climb.fbx", "parkour_climb_up.skanim", state = "CLIMB_UP",
            windows = listOf(SkWarpWindow(TOP, 0f, 1f, vertical = true)),
            curves = mapOf(LEFT_HAND to keys(0f to 1f, 0.6f to 1f, 0.75f to 0f), RIGHT_HAND to keys(0f to 1f, 0.6f to 1f, 0.75f to 0f),
                LEFT_FOOT to keys(0f to 0f, 0.85f to 0f, 0.95f to 1f), RIGHT_FOOT to keys(0f to 0f, 0.85f to 0f, 0.95f to 1f)),
        ),
        // Braced (feet on the wall): a step sideways and letting go.
        Spec("Braced Hang Hop Right.fbx", "parkour_braced_hop_right.skanim", loop = true,
            windows = listOf(SkWarpWindow(SIDE, 0f, 1f, yaw = false)), curves = mapOf(LEFT_HAND to HOLDING, RIGHT_HAND to HOLDING)),
        // Letting go (1.7 s): the hands leave at 30 %, the feet land 0.7 m lower at 60 %.
        Spec("Braced Hang Drop.fbx", "parkour_ledge_drop.skanim", state = "DROP",
            windows = listOf(SkWarpWindow(LAND, 0.3f, 0.6f, vertical = true)),
            curves = mapOf(LEFT_HAND to keys(0f to 1f, 0.25f to 1f, 0.35f to 0f), RIGHT_HAND to keys(0f to 1f, 0.25f to 1f, 0.35f to 0f))),
        // Jumping down 1 m (2.6 s, landing at 60 %) and a landing roll that ends running (1.4 s, 5.3 m, down at 60 %).
        Spec("JumpDown.fbx", "parkour_jump_down.skanim", windows = listOf(SkWarpWindow(LAND, 0.3f, 0.6f, vertical = true))),
        Spec("Quick Roll To Run.fbx", "parkour_roll_to_run.skanim", windows = listOf(SkWarpWindow(LAND, 0f, 0.6f))),
        // Swinging on a rope or bar: no traversal state yet.
        Spec("Rope Swinging.fbx", "parkour_rope_swing.skanim", loop = true, curves = mapOf(LEFT_HAND to HOLDING, RIGHT_HAND to HOLDING)),
        Spec("Run And Swing.fbx", "parkour_run_and_swing.skanim"),
        // Added 2026-12-07 (ANI-51), played by the GPL-61 states STEP_UP, WALL_CLIMB (and its WALL_CLIMB_DOWN variant),
        // LADDER and WALL_RUN, which follow the clips' root movement.
        // A step onto a 0.56 m ledge (1.4 s): up from 40 to 80 %, 1.06 m forward; "top" lands the feet on it.
        Spec("StepUp.fbx", "parkour_step_up.skanim", state = "STEP_UP", windows = listOf(SkWarpWindow(TOP, 0.3f, 0.85f, vertical = true))),
        // Free climbing a wall up or down, 1.15 m per 2 s cycle; hands and feet on the wall all along.
        Spec("Climbing Up Wall.fbx", "parkour_wall_up.skanim", state = "WALL_CLIMB", loop = true, curves = ON_WALL),
        Spec("Climbing Down Wall.fbx", "parkour_wall_down.skanim", state = "WALL_CLIMB_DOWN", loop = true, curves = ON_WALL),
        // Up a ladder, 0.46 m per 0.77 s cycle.
        Spec("Climbing Ladder.fbx", "parkour_ladder.skanim", state = "LADDER", loop = true, curves = ON_WALL),
        // Running up a 2 m wall onto its top (1.8 s): the foot hits the wall at about 25 %, the hands reach the edge
        // at about 45 %, the hips are on top at 90 %. "ledge" brings the hands to the edge, "top" the body onto it.
        Spec(
            "Sprint To Wall Climb.fbx", "parkour_wall_run_climb.skanim", state = "WALL_RUN",
            windows = listOf(SkWarpWindow(LEDGE, 0.1f, 0.45f, vertical = true), SkWarpWindow(TOP, 0.45f, 0.9f, vertical = true)),
            curves = mapOf(LEFT_HAND to keys(0f to 0f, 0.4f to 0f, 0.48f to 1f, 0.7f to 1f, 0.8f to 0f), RIGHT_HAND to keys(0f to 0f, 0.4f to 0f, 0.48f to 1f, 0.7f to 1f, 0.8f to 0f)),
        ),
    )

    /**
     * The skater's clips (ANI-51), in place: their names are the skater controller's motion names, so the clips replace
     * the procedural `ollie` and `push` poses (a clip wins over a pose of the same name) and `skate riding`.
     */
    val SKATE_SPECS = listOf(
        // The pop to touchdown only (30 to 65 % of the 2.2 s source): gameplay pops on the button, so the source's
        // crouch lead-in would lag it, and the controller's "land" takes over at touchdown.
        Spec("GoodOllieBase.fbx", "skate_ollie.skanim", name = "ollie", rootMotion = false, dir = SKATE_DIR, keep = 0.3f..0.65f),
        Spec("Skateboarding.fbx", "skate_ride.skanim", name = "skate ride", loop = true, rootMotion = false, dir = SKATE_DIR),
        Spec("Skateboarding_pushing.fbx", "skate_push.skanim", name = "push", loop = true, rootMotion = false, dir = SKATE_DIR),
    )

    /** Every clip the build writes. */
    val ALL = SPECS + SKATE_SPECS

    /** The traversal state name to the clip name it plays (what `TraversalComponent.animations` should hold). */
    val STATE_CLIPS: Map<String, String> = SPECS.filter { it.state != null }.associate { it.state!! to clipName(it) }

    /** When [clip]'s authored hips path is highest (s), sampled every 1/120 s; 0 without a path. */
    fun apexTime(clip: Animation): Float {
        val offsets = clip.rootOffsets ?: return 0f
        val v = org.joml.Vector3f()
        var best = 0f
        var bestY = Float.NEGATIVE_INFINITY
        val steps = kotlin.math.ceil(clip.duration * 120f).toInt().coerceAtLeast(1)
        for (i in 0..steps) {
            val t = clip.duration * i / steps
            offsets.sampleVector3f(t, v)
            if (v.y > bestY) { bestY = v.y; best = t }
        }
        return best
    }

    fun clipName(spec: Spec) = spec.name.ifBlank { spec.file.substringBeforeLast('.') }

    /** [clip] (loaded from [spec]'s FBX) as an authored clip for [target]: root movement baked, reduced, windows and curves added. */
    fun author(spec: Spec, clip: Animation, target: Skeleton): SkClip {
        val editable = SkAnimFormat.fromAnimation(clip)
        val baked = if (spec.rootMotion) RootMotionBake.bake(editable, clip, target) else editable
        val start = if (spec.fromApex) apexTime(clip) else spec.keep.start * baked.duration
        val kept = if (start == 0f && spec.keep.endInclusive == 1f) baked else ClipEditing.trim(baked, start, spec.keep.endInclusive * baked.duration)
        val base = Reduction.reduce(kept)
        val d = base.duration
        return base.copy(
            name = clipName(spec),
            loop = spec.loop,
            warpWindows = spec.windows.map { it.copy(start = it.start * d, end = it.end * d) },
            ikCurves = spec.curves.map { (chain, keys) -> SkIkCurve(chain, smooth = true, keys = keys.map { it.copy(time = it.time * d) }) },
        )
    }
}
