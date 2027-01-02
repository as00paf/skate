package com.pafoid.skate.engine.assets.defaults.clips

import com.pafoid.skate.engine.animation.edit.SkWarpWindow
import com.pafoid.skate.engine.animation.edit.SkWeightKey

/**
 * The raw FBX files are never committed (Mixamo terms): `tools/scripts/mixamo_parkour.sh` copies them from the
 * human's download folder into [BUILD_DIR] and runs `MixamoParkourBuildTest`, which writes the clips. Only the
 * authored clips ship. They are on James's Mixamo rig, so they play on him without retargeting.
 */
object MixamoParkourClips {
    const val DIR = "engine:Animations/Parkour/Mixamo/"

    /** Relative to the project, git-ignored. */
    const val BUILD_DIR = "build/mixamo/parkour"

    /**
     * Our own keys, not Mixamo's: `tools/scripts/parkour_clips.py` writes it. It starts in the hang, facing the
     * wall, and its hips turn half round by themselves. Its marks are `push`, `off` (the last foot leaves the wall)
     * and `ready`.
     */
    const val JUMP_BACK = "engine:Animations/Parkour/parkour_jump_back.skanim"

    /**
     * By the same script, two loops on an edge with wall under it, the feet on the wall: the hang that every clip on an
     * edge starts and ends in, and hand over hand along it, 0.56 m a loop.
     */
    const val BRACED_HANG = "engine:Animations/Parkour/parkour_braced_hang.skanim"
    const val BRACED_SHIMMY_RIGHT = "engine:Animations/Parkour/parkour_braced_shimmy_right.skanim"
    const val BRACED_SHIMMY_LEFT = "engine:Animations/Parkour/parkour_braced_shimmy_left.skanim"

    /**
     * From the hang on one edge to the hang on the next, by the same script: 1.8 m up, or 1.2 m beside. Their marks are
     * `push`, `off` (the last foot leaves the wall) and `catch` (the first hand is on the next edge).
     */
    const val HOP_UP = "engine:Animations/Parkour/parkour_hop_up.skanim"
    const val HOP_BESIDE_RIGHT = "engine:Animations/Parkour/parkour_hop_beside_right.skanim"
    const val HOP_BESIDE_LEFT = "engine:Animations/Parkour/parkour_hop_beside_left.skanim"

    /**
     * By the same script, from standing with an edge 0.35 m ahead: he turns to his right, kneels and lets himself down
     * to the hang, or to the start of the ladder clip. Their marks are `hold` (both hands on the edge) and `down`.
     */
    const val GET_DOWN = "engine:Animations/Parkour/parkour_get_down.skanim"
    const val GET_DOWN_LADDER = "engine:Animations/Parkour/parkour_get_down_ladder.skanim"

    /** By the same script: along a climbing wall, a loop of 0.5 m at 0.6 m/s. */
    const val WALL_SIDE_RIGHT = "engine:Animations/Parkour/parkour_wall_side_right.skanim"
    const val WALL_SIDE_LEFT = "engine:Animations/Parkour/parkour_wall_side_left.skanim"

    /** Our own clips by the state or pose that plays them, beside [STATE_CLIPS]. */
    val OWN_STATE_CLIPS: Map<String, String> = mapOf(
        "JUMP_BACK" to JUMP_BACK, "HANG_BRACED" to BRACED_HANG, "SHIMMY_BRACED" to BRACED_SHIMMY_RIGHT,
        "SHIMMY_BRACED_LEFT" to BRACED_SHIMMY_LEFT, "HOP_UP" to HOP_UP, "HOP_RIGHT" to HOP_BESIDE_RIGHT,
        "HOP_LEFT" to HOP_BESIDE_LEFT, "GET_DOWN" to GET_DOWN, "GET_DOWN_LADDER" to GET_DOWN_LADDER,
        "WALL_SIDE" to WALL_SIDE_RIGHT, "WALL_SIDE_LEFT" to WALL_SIDE_LEFT,
    )

    /** The skater's controller lists these clips. */
    const val SKATE_DIR = "engine:Animations/Skate/"

    fun reference(spec: Spec) = spec.dir + spec.file

    /**
     * [source]: a download, else one of the engine's own clips. [state] null: a move no state uses yet. Warp window
     * ends and IK weight key times are fractions of the clip.
     */
    data class Spec(
        val source: String,
        val file: String,
        val state: String? = null,
        val loop: Boolean = false,
        /** Blank: the file name without extension. */
        val name: String = "",
        /** Off, the clip plays in place with its hips at bind height, unless [groundFeet]. */
        val rootMotion: Boolean = true,
        /** In place: the hips are lowered so the feet of the kept first frame stand on the model's floor. */
        val groundFeet: Boolean = false,
        /** In place: the hips keep the first frame's height all along. */
        val flatHips: Boolean = false,
        /** The source faces backward (-Z): turned to face +Z like every other clip. */
        val turnAround: Boolean = false,
        /** The kept part plays forward then backward: a seamless loop of a swing. */
        val pingPong: Boolean = false,
        /** Seconds of the authored clip, 0 keeps the source's pace. */
        val duration: Float = 0f,
        val dir: String = DIR,
        /** By bone, two fractions of the kept part: it turns straight from its pose at one to its pose at the other. */
        val bridges: Map<String, ClosedFloatingPointRange<Float>> = emptyMap(),
        /** Fractions of the source clip: cuts a lead-in or tail. */
        val keep: ClosedFloatingPointRange<Float> = 0f..1f,
        val fromApex: Boolean = false,
        /** For a fast move: takes the corners out of its keys, which at 30 a second show as jerks. */
        val smooth: Boolean = false,
        val windows: List<SkWarpWindow> = emptyList(),
        /** Weight keys are (fraction of the clip, weight). */
        val curves: Map<String, List<SkWeightKey>> = emptyMap(),
    )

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

    /** The vault leans on the left hand only. */
    private val VAULT_HAND = keys(0f to 0f, 0.16f to 0f, 0.22f to 1f, 0.27f to 1f, 0.37f to 0f)
    private val GRABBING = keys(0f to 0f, 0.4f to 0f, 0.48f to 1f, 1f to 1f)

    private val ON_WALL = mapOf(LEFT_HAND to HOLDING, RIGHT_HAND to HOLDING, LEFT_FOOT to HOLDING, RIGHT_FOOT to HOLDING)

    /** A free hang: the feet are off the wall. */
    private val HANGING = mapOf(LEFT_HAND to HOLDING, RIGHT_HAND to HOLDING, LEFT_FOOT to FREE, RIGHT_FOOT to FREE)

    val SPECS = listOf(
        Spec(
            "Vault.fbx", "parkour_vault.skanim", state = "VAULT", smooth = true,
            windows = listOf(
                SkWarpWindow(PLANT, 0.12f, 0.3f, vertical = true), SkWarpWindow(LAND, 0.3f, 0.63f, vertical = true),
            ),
            curves = mapOf(LEFT_HAND to VAULT_HAND, RIGHT_HAND to FREE),
            bridges = mapOf("LeftArm" to 0.33f..0.48f, "LeftForeArm" to 0.3f..0.41f),
        ),
        Spec(
            "Vault2.fbx", "parkour_vault_2.skanim",
            windows = listOf(SkWarpWindow(PLANT, 0f, 0.2f, vertical = true), SkWarpWindow(LAND, 0.2f, 0.8f, vertical = true)),
            curves = mapOf(LEFT_HAND to keys(0f to 0f, 0.12f to 1f, 0.3f to 1f, 0.4f to 0f), RIGHT_HAND to keys(0f to 0f, 0.12f to 1f, 0.3f to 1f, 0.4f to 0f)),
        ),
        Spec(
            "Jump To Freehang.fbx", "parkour_ledge_grab.skanim", state = "GRAB",
            windows = listOf(SkWarpWindow(LEDGE, 0.2f, 0.45f, vertical = true)),
            curves = mapOf(LEFT_HAND to GRABBING, RIGHT_HAND to GRABBING,
                LEFT_FOOT to FREE, RIGHT_FOOT to FREE),
        ),
        Spec("Hanging Idle.fbx", "parkour_hang.skanim", state = "HANG", loop = true, curves = HANGING),
        Spec("Free Hang Hop Right.fbx", "parkour_shimmy_right.skanim", state = "SHIMMY", loop = true,
            windows = listOf(SkWarpWindow(SIDE, 0f, 1f, yaw = false)), curves = HANGING),
        Spec("Free Hang Hop Left.fbx", "parkour_shimmy_left.skanim", state = "SHIMMY_LEFT", loop = true,
            windows = listOf(SkWarpWindow(SIDE, 0f, 1f, yaw = false)), curves = HANGING),
        Spec(
            "Freehang Climb.fbx", "parkour_climb_up.skanim", state = "CLIMB_UP",
            windows = listOf(SkWarpWindow(TOP, 0f, 1f, vertical = true)),
            curves = mapOf(LEFT_HAND to keys(0f to 1f, 0.6f to 1f, 0.75f to 0f), RIGHT_HAND to keys(0f to 1f, 0.6f to 1f, 0.75f to 0f),
                LEFT_FOOT to keys(0f to 0f, 0.85f to 0f, 0.95f to 1f), RIGHT_FOOT to keys(0f to 0f, 0.85f to 0f, 0.95f to 1f)),
        ),
        Spec("Braced Hang Drop.fbx", "parkour_ledge_drop.skanim", state = "DROP",
            windows = listOf(SkWarpWindow(LAND, 0.3f, 0.6f, vertical = true)),
            curves = mapOf(LEFT_HAND to keys(0f to 1f, 0.25f to 1f, 0.35f to 0f), RIGHT_HAND to keys(0f to 1f, 0.25f to 1f, 0.35f to 0f))),
        Spec("JumpDown.fbx", "parkour_jump_down.skanim", windows = listOf(SkWarpWindow(LAND, 0.3f, 0.6f, vertical = true))),
        Spec(
            "Quick Roll To Run.fbx", "parkour_roll_to_run.skanim", rootMotion = false,
            keep = 0.2f..0.95f, duration = 0.6f,
        ),
        Spec(
            "running.fbx", "parkour_push_off_left.skanim", rootMotion = false, groundFeet = true,
            keep = 0.12f..0.34f, duration = 0.55f,
        ),
        Spec(
            "running.fbx", "parkour_push_off_right.skanim", rootMotion = false, groundFeet = true,
            keep = 0.62f..0.84f, duration = 0.55f,
        ),
        Spec("Rope Swinging.fbx", "parkour_rope_swing.skanim", loop = true, curves = mapOf(LEFT_HAND to HOLDING, RIGHT_HAND to HOLDING)),
        Spec("Run And Swing.fbx", "parkour_run_and_swing.skanim"),
        Spec(
            "Run And Swing.fbx", "parkour_monkey_bars.skanim", state = "BARS", loop = true, rootMotion = false,
            keep = 0.42f..0.56f, pingPong = true, duration = 1.7f,
            curves = mapOf(LEFT_HAND to HOLDING, RIGHT_HAND to HOLDING),
        ),
        Spec("StepUp.fbx", "parkour_step_up.skanim", state = "STEP_UP", windows = listOf(SkWarpWindow(TOP, 0.3f, 0.85f, vertical = true))),
        Spec("Climbing Up Wall.fbx", "parkour_wall_up.skanim", state = "WALL_CLIMB", loop = true, curves = ON_WALL),
        Spec("Climbing Down Wall.fbx", "parkour_wall_down.skanim", state = "WALL_CLIMB_DOWN", loop = true, curves = ON_WALL),
        Spec(
            "Climbing Ladder.fbx", "parkour_ladder.skanim", state = "LADDER", loop = true, turnAround = true,
            curves = ON_WALL,
        ),
        Spec(
            "Sprint To Wall Climb.fbx", "parkour_wall_run_climb.skanim", state = "WALL_RUN", smooth = true,
            windows = listOf(SkWarpWindow(LEDGE, 0.1f, 0.45f, vertical = true), SkWarpWindow(TOP, 0.45f, 0.9f, vertical = true)),
            curves = mapOf(LEFT_HAND to keys(0f to 0f, 0.4f to 0f, 0.48f to 1f, 0.7f to 1f, 0.8f to 0f), RIGHT_HAND to keys(0f to 0f, 0.4f to 0f, 0.48f to 1f, 0.7f to 1f, 0.8f to 0f)),
        ),
        Spec(
            "Running Slide.fbx", "parkour_run_slide.skanim", rootMotion = false, groundFeet = true, duration = 1.4f,
            smooth = true,
        ),
        Spec("crawl.fbx", "parkour_crawl.skanim", loop = true, rootMotion = false, groundFeet = true),
        Spec("Walking_balanced.fbx", "parkour_balance.skanim", loop = true, rootMotion = false, groundFeet = true),
        Spec(
            "Wall Run.fbx", "parkour_wall_run_right.skanim", state = "WALL_RUN_SIDE", rootMotion = false,
            flatHips = true,
        ),
        Spec(
            "Wall Run_left.fbx", "parkour_wall_run_left.skanim", state = "WALL_RUN_SIDE_LEFT", rootMotion = false,
            flatHips = true,
        ),
    )

    /**
     * Played in place, crouched as authored. Their names are the skater controller's motion names: a clip wins over a
     * pose of the same name.
     */
    val SKATE_SPECS = listOf(
        Spec(
            "GoodOllieBase.fbx", "skate_ollie.skanim", name = "ollie", rootMotion = false, groundFeet = true,
            dir = SKATE_DIR, keep = 0.3f..0.65f,
        ),
    )

    val ALL = SPECS + SKATE_SPECS

    val STATE_CLIPS: Map<String, String> =
        SPECS.mapNotNull { spec -> spec.state?.let { it to clipName(spec) } }.toMap()

    fun clipName(spec: Spec) = spec.name.ifBlank { spec.file.substringBeforeLast('.') }
}
