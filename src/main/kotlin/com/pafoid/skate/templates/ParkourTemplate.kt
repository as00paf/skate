package com.pafoid.skate.templates

import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.ik.IkPreset
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.defaults.clips.CrouchClips
import com.pafoid.skate.engine.assets.defaults.clips.MixamoParkourClips
import com.pafoid.skate.engine.assets.defaults.clips.MixamoSwimClips
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.ClimbKind
import com.pafoid.skate.engine.ecs.components.ClimbableComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.FootIkComponent
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.ecs.components.WaterMaterials
import com.pafoid.skate.engine.ecs.components.WaterPreset
import com.pafoid.skate.engine.ecs.config.FogMode
import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.gameplay.LandingMath
import com.pafoid.skate.engine.gameplay.PushOff
import com.pafoid.skate.engine.gameplay.WaterResponse
import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import com.pafoid.skate.engine.ui.ActionPlaceholders
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIImageComponent
import com.pafoid.skate.engine.ui.UITextComponent
import org.joml.Vector3f
import org.joml.Vector4f
import java.io.File

object ParkourTemplate : ProjectTemplate {
    const val ID = "parkour"
    const val SCENE_NAME = "Parkour"
    const val RUNNER = "Runner"
    const val CAMERA = "Camera"
    const val CONTROLLER = "CourseController"
    const val GOAL = "Goal"
    const val SCRIPT_FILE = "course.kts"
    const val SCRIPT_RESOURCE = "/templates/parkour/course.kts"
    const val RESTART_ACTION = "parkour.restart"

    const val HALF_WIDTH = 10f
    const val RUNNER_MASS = 80f
    const val RUNNER_HEIGHT = 1.82f
    const val RUNNER_RADIUS = 0.25f

    const val RUNNER_TURN_RATE = 16f
    const val RUNNER_AUTO_VAULT_SPEED = 4f
    private const val PRESS_MEMORY = 0.3f

    const val VAULT_LANDING = 1.2f
    const val CLIMB_UP_SECONDS = 1.2f

    const val SHIMMY_SPEED = 0.8f

    private val RUNNER_EXTRA_CLIPS = setOf(
        "parkour_roll_to_run", "parkour_rope_swing", "parkour_run_slide", "parkour_crawl", "parkour_balance",
        "parkour_push_off_left", "parkour_push_off_right",
    )

    val RUNNER_SWIM_CLIPS: List<MixamoParkourClips.Spec> = MixamoSwimClips.SPECS.filterNot { it.fromApex }
    val RUNNER_PARKOUR_CLIPS: List<MixamoParkourClips.Spec> = MixamoParkourClips.SPECS.filter {
        it.state != null || MixamoParkourClips.clipName(it) in RUNNER_EXTRA_CLIPS
    }

    const val VAULT = "Vault box (run into it)"
    const val STAIRS = "Stairs (feet on the treads)"
    const val STEP_UP = "Step up (walk into it)"
    const val WALL_RUN = "Wall run (run, Space 1.2 to 3 m before it)"
    const val LEDGE = "Ledge (Space at it to grab, W to climb up)"
    const val DROP = "Drop (grab, Ctrl to let go)"
    const val SHIMMY_WALL = "Shimmy wall (grab, D to the open end, climb)"
    const val SHIMMY_ROOF = "Shimmy roof"
    const val CLIMB_WALL = "Climbing wall (Space at it, W to climb)"
    const val LADDER = "Ladder (walk into it)"
    const val LADDER_PLATFORM = "Ladder platform"
    const val POOL = "Pool (dive in, swim, Space at the far edge to climb out)"
    const val POOL_EDGE = "Pool far edge"
    const val SLIDE = "Slide bar (run, Ctrl to slide under)"
    const val CRAWL = "Crawl tunnel (Ctrl, crawl under)"
    const val BALANCE = "Balance beam (walk across)"
    const val POLE = "Pole (Space at it, W up, Ctrl slides down)"
    const val BARS = "Monkey bars (jump under them, W along)"
    const val SWING = "Swing bar (run and jump at it, Space lets go)"
    const val SIDE_WALL = "Side wall (run and jump along it)"
    const val GRAVEL_PATCH = "Gravel patch"

    const val VAULT_Z = -10f
    const val VAULT_HEIGHT = 1f
    const val VAULT_DEPTH = 0.4f
    const val STAIRS_Z = -22f
    const val STAIRS_STEPS = 5
    const val STAIRS_RISER = 0.15f
    const val STAIRS_TREAD = 0.3f
    const val STAIRS_LANDING = 1.5f
    const val STEP_UP_Z = -34f
    const val STEP_UP_HEIGHT = 0.35f
    const val STEP_UP_DEPTH = 1f
    const val WALL_RUN_Z = -46f
    const val LEDGE_Z = -58f
    const val DROP_Z = -70f
    const val DROP_HEIGHT = 1.8f
    const val DROP_DEPTH = 1.5f
    const val WALL_HEIGHT = 2f
    const val WALL_DEPTH = 2f
    const val SHIMMY_WALL_Z = -82f
    const val SHIMMY_OPEN_WIDTH = 1.5f
    const val ROOF_GAP = 1.2f
    const val CLIMB_WALL_Z = -94f
    const val CLIMB_WALL_HEIGHT = 3.2f
    const val LADDER_Z = -106f

    const val LADDER_HEIGHT = 3f
    const val LADDER_HALF_WIDTH = 0.3f
    const val LADDER_THICKNESS = 0.1f
    const val POOL_NEAR_Z = -118f
    const val POOL_FAR_Z = -130f
    const val POOL_FREEBOARD = 0.3f
    const val POOL_DEPTH = 3f
    const val SLIDE_Z = -138f

    const val SLIDE_BOTTOM = 1.4f
    const val SLIDE_DEPTH = 1f
    const val CRAWL_Z = -150f

    const val CRAWL_BOTTOM = 1.2f
    const val CRAWL_DEPTH = 5f
    const val BALANCE_Z = -165f
    const val BALANCE_LENGTH = 8f
    const val BEAM_HALF_WIDTH = 0.15f
    const val POLE_Z = -180f
    const val POLE_HALF = 0.075f
    const val POLE_HEIGHT = 6f
    const val BARS_Z = -192f
    const val BARS_LENGTH = 8f
    const val BARS_HEIGHT = 2.4f
    const val BARS_HALF_WIDTH = 0.4f
    const val SWING_Z = -208f
    const val SWING_PIT = 5f
    const val SWING_HEIGHT = 2.6f
    const val SIDE_WALL_Z = -222f
    const val SIDE_WALL_PIT = 7f

    const val SIDE_WALL_X = 1.2f
    const val SIDE_WALL_HEIGHT = 4f
    const val GOAL_Z = -242f
    const val GOAL_HALF = 1.5f
    const val FLOOR_START_Z = 5f
    const val GRAVEL_NEAR_Z = -13f
    const val GRAVEL_FAR_Z = -19f
    const val FLOOR_END_Z = -248f

    val PITS: List<Pair<Float, Float>> = listOf(
        BALANCE_Z to BALANCE_Z - BALANCE_LENGTH,
        BARS_Z to BARS_Z - BARS_LENGTH,
        SWING_Z to SWING_Z - SWING_PIT,
        SIDE_WALL_Z to SIDE_WALL_Z - SIDE_WALL_PIT,
    )

    data class CourseBox(
        val name: String, val min: Vector3f, val max: Vector3f, val color: Vector4f, val climb: ClimbKind? = null,
        val surface: String = SurfaceTypes.CONCRETE.id,
    ) {
        val center: Vector3f get() = Vector3f(min).add(max).mul(0.5f)
        val half: Vector3f get() = Vector3f(max).sub(min).mul(0.5f)
        internal val slab get() = ParkourTiles.Slab(name, min, max)
    }

    data class Station(val move: String, val obstacle: String, val faceZ: Float)

    val STATIONS: List<Station> = listOf(
        Station("VAULT", VAULT, VAULT_Z),
        Station("STAIRS", "$STAIRS up 1", STAIRS_Z),
        Station("STEP_UP", STEP_UP, STEP_UP_Z),
        Station("WALL_RUN", WALL_RUN, WALL_RUN_Z),
        Station("LEDGE", LEDGE, LEDGE_Z),
        Station("DROP", DROP, DROP_Z),
        Station("SHIMMY", SHIMMY_WALL, SHIMMY_WALL_Z),
        Station("WALL_CLIMB", CLIMB_WALL, CLIMB_WALL_Z),
        Station("LADDER", LADDER, LADDER_Z),
        Station("SWIM", POOL, POOL_NEAR_Z),
        Station("SLIDE", SLIDE, SLIDE_Z),
        Station("CRAWL", CRAWL, CRAWL_Z),
        Station("BALANCE", BALANCE, BALANCE_Z),
        Station("POLE", POLE, POLE_Z),
        Station("BARS", BARS, BARS_Z),
        Station("SWING", SWING, SWING_Z),
        Station("SIDE_WALL_RUN", SIDE_WALL, SIDE_WALL_Z),
    )

    internal val FLOOR = Vector4f(0.5f, 0.52f, 0.56f, 1f)
    private val HAZE = Vector3f(0.78f, 0.85f, 0.92f)
    private val ORANGE = Vector4f(0.85f, 0.5f, 0.2f, 1f)
    private val STONE = Vector4f(0.6f, 0.58f, 0.52f, 1f)
    private val BLUE = Vector4f(0.35f, 0.55f, 0.75f, 1f)
    private val GREEN = Vector4f(0.35f, 0.65f, 0.4f, 1f)
    private val RED = Vector4f(0.75f, 0.35f, 0.3f, 1f)
    private val BROWN = Vector4f(0.55f, 0.4f, 0.3f, 1f)
    private val ROOF = Vector4f(0.3f, 0.3f, 0.36f, 1f)
    private val YELLOW = Vector4f(1f, 0.85f, 0.1f, 1f)
    private val TILE = Vector4f(0.75f, 0.85f, 0.88f, 1f)
    private val PURPLE = Vector4f(0.55f, 0.4f, 0.7f, 1f)
    private val STEEL = Vector4f(0.7f, 0.72f, 0.75f, 1f)
    private val GRAVEL = Vector4f(0.48f, 0.38f, 0.28f, 1f)

    private val WOOD = SurfaceTypes.WOOD.id
    private val METAL = SurfaceTypes.METAL.id
    private val BRICK = SurfaceTypes.BRICK.id
    private val TILES = SurfaceTypes.TILE.id
    private val GRAVEL_SURFACE = SurfaceTypes.GRAVEL.id

    private fun across(name: String, zNear: Float, depth: Float, bottom: Float, top: Float, color: Vector4f, climb: ClimbKind? = null) =
        CourseBox(name, Vector3f(-HALF_WIDTH, bottom, zNear - depth), Vector3f(HALF_WIDTH, top, zNear), color, climb)

    private const val POOL_WALL = 0.5f
    val POOL_SURFACE: Float get() = -POOL_FREEBOARD
    val POOL_BOTTOM: Float get() = POOL_SURFACE - POOL_DEPTH

    val COURSE: List<CourseBox> = buildList {
        add(across("Floor", FLOOR_START_Z, FLOOR_START_Z - GRAVEL_NEAR_Z, -0.5f, 0f, FLOOR))
        add(across(GRAVEL_PATCH, GRAVEL_NEAR_Z, GRAVEL_NEAR_Z - GRAVEL_FAR_Z, -0.5f, 0f, GRAVEL) of GRAVEL_SURFACE)
        add(across("Floor past the gravel", GRAVEL_FAR_Z, GRAVEL_FAR_Z - POOL_NEAR_Z, -0.5f, 0f, FLOOR))
        var near = POOL_FAR_Z
        (PITS + (FLOOR_END_Z to FLOOR_END_Z)).forEachIndexed { i, (pitNear, pitFar) ->
            add(CourseBox("Floor beyond the pool $i", Vector3f(-HALF_WIDTH, -0.5f, pitNear), Vector3f(HALF_WIDTH, 0f,
                near), FLOOR))
            near = pitFar
        }
        add(across(VAULT, VAULT_Z, VAULT_DEPTH, 0f, VAULT_HEIGHT, ORANGE) of WOOD)
        var z = STAIRS_Z
        for (i in 1 until STAIRS_STEPS) {
            add(across("$STAIRS up $i", z, STAIRS_TREAD, 0f, i * STAIRS_RISER, STONE)); z -= STAIRS_TREAD
        }
        add(across("$STAIRS landing", z, STAIRS_LANDING, 0f, STAIRS_STEPS * STAIRS_RISER, STONE)); z -= STAIRS_LANDING
        for (i in STAIRS_STEPS - 1 downTo 1) {
            add(across("$STAIRS down $i", z, STAIRS_TREAD, 0f, i * STAIRS_RISER, STONE)); z -= STAIRS_TREAD
        }
        add(across(STEP_UP, STEP_UP_Z, STEP_UP_DEPTH, 0f, STEP_UP_HEIGHT, STONE))
        add(across(WALL_RUN, WALL_RUN_Z, WALL_DEPTH, 0f, WALL_HEIGHT, RED) of BRICK)
        add(across(LEDGE, LEDGE_Z, WALL_DEPTH, 0f, WALL_HEIGHT, BLUE))
        add(across(DROP, DROP_Z, DROP_DEPTH, 0f, DROP_HEIGHT, GREEN))
        add(across(SHIMMY_WALL, SHIMMY_WALL_Z, WALL_DEPTH, 0f, WALL_HEIGHT, BLUE))
        add(CourseBox(SHIMMY_ROOF,
            Vector3f(-HALF_WIDTH, WALL_HEIGHT + ROOF_GAP, SHIMMY_WALL_Z - WALL_DEPTH),
            Vector3f(HALF_WIDTH - SHIMMY_OPEN_WIDTH, WALL_HEIGHT + ROOF_GAP + 0.2f, SHIMMY_WALL_Z), ROOF) of METAL)
        add(across(CLIMB_WALL, CLIMB_WALL_Z, WALL_DEPTH, 0f, CLIMB_WALL_HEIGHT, BROWN, ClimbKind.WALL) of WOOD)
        add(across(LADDER_PLATFORM, LADDER_Z - LADDER_THICKNESS, WALL_DEPTH, 0f, LADDER_HEIGHT, ROOF) of METAL)
        add(CourseBox(LADDER, Vector3f(-LADDER_HALF_WIDTH, 0f, LADDER_Z - LADDER_THICKNESS), Vector3f(LADDER_HALF_WIDTH, LADDER_HEIGHT, LADDER_Z),
            YELLOW, ClimbKind.LADDER) of METAL)
        val poolBottom = POOL_BOTTOM
        add(CourseBox("Pool floor", Vector3f(-HALF_WIDTH - POOL_WALL, poolBottom - POOL_WALL, POOL_FAR_Z - POOL_WALL),
            Vector3f(HALF_WIDTH + POOL_WALL, poolBottom, POOL_NEAR_Z + POOL_WALL), TILE) of TILES)
        add(CourseBox("Pool near wall", Vector3f(-HALF_WIDTH, poolBottom, POOL_NEAR_Z),
            Vector3f(HALF_WIDTH, -0.5f, POOL_NEAR_Z + POOL_WALL), TILE) of TILES)
        add(CourseBox(POOL_EDGE, Vector3f(-HALF_WIDTH, poolBottom, POOL_FAR_Z - POOL_WALL),
            Vector3f(HALF_WIDTH, -0.5f, POOL_FAR_Z), TILE) of TILES)
        add(CourseBox("Pool left wall", Vector3f(-HALF_WIDTH - POOL_WALL, poolBottom, POOL_FAR_Z - POOL_WALL),
            Vector3f(-HALF_WIDTH, 0f, POOL_NEAR_Z + POOL_WALL), TILE) of TILES)
        add(CourseBox("Pool right wall", Vector3f(HALF_WIDTH, poolBottom, POOL_FAR_Z - POOL_WALL),
            Vector3f(HALF_WIDTH + POOL_WALL, 0f, POOL_NEAR_Z + POOL_WALL), TILE) of TILES)
        add(across(SLIDE, SLIDE_Z, SLIDE_DEPTH, SLIDE_BOTTOM, WALL_HEIGHT + 0.2f, PURPLE) of METAL)
        add(across(CRAWL, CRAWL_Z, CRAWL_DEPTH, CRAWL_BOTTOM, CRAWL_BOTTOM + 0.4f, PURPLE) of METAL)
        add(CourseBox(BALANCE, Vector3f(-BEAM_HALF_WIDTH, -0.3f, BALANCE_Z - BALANCE_LENGTH), Vector3f(BEAM_HALF_WIDTH,
            0f, BALANCE_Z), BROWN) of WOOD)
        add(CourseBox(POLE, Vector3f(-POLE_HALF, 0f, POLE_Z - 2f * POLE_HALF), Vector3f(POLE_HALF, POLE_HEIGHT,
            POLE_Z), STEEL, ClimbKind.POLE) of METAL)
        add(CourseBox(BARS, Vector3f(-BARS_HALF_WIDTH, BARS_HEIGHT, BARS_Z - BARS_LENGTH - 1f), Vector3f(BARS_HALF_WIDTH, BARS_HEIGHT + 0.08f, BARS_Z + 1f),
            STEEL, ClimbKind.BARS) of METAL)
        add(across(SWING, SWING_Z - 0.5f, 0.08f, SWING_HEIGHT, SWING_HEIGHT + 0.08f, STEEL, ClimbKind.SWING) of METAL)
        add(CourseBox(SIDE_WALL, Vector3f(SIDE_WALL_X, -1f, SIDE_WALL_Z - SIDE_WALL_PIT - 1f),
            Vector3f(SIDE_WALL_X + 0.5f, SIDE_WALL_HEIGHT, SIDE_WALL_Z + 1f), RED) of BRICK)
    }

    val START: Vector3f get() = Vector3f(0f, 0.05f, 0f)

    private val JUMP = ActionPlaceholders.placeholder(CharacterActions.JUMP)
    private val CROUCH = ActionPlaceholders.placeholder(CharacterActions.CROUCH)
    private val SPRINT = ActionPlaceholders.placeholder(CharacterActions.SPRINT)
    private val SIDEWAYS = ActionPlaceholders.placeholder(CharacterActions.MOVE_X)
    private val ALONG = ActionPlaceholders.placeholder(CharacterActions.MOVE_Y)

    private val strings = mapOf(
        "parkour.time" to TemplateText("Time  %s", "Temps  %s"),
        "parkour.best" to TemplateText("Best  %s", "Record  %s"),
        "parkour.ready" to TemplateText("Run to start the clock", "Courez pour lancer le chrono"),
        "parkour.finished" to TemplateText(
            "Finished in %s!  {action:$RESTART_ACTION} to run again",
            "Terminé en %s !  {action:$RESTART_ACTION} pour recommencer",
        ),
        "parkour.hint.vault" to TemplateText(
            "Vault: run into the box (or jump close to it)",
            "Saut d'obstacle : courez vers la caisse (ou sautez juste devant)",
        ),
        "parkour.hint.stairs" to TemplateText(
            "Stairs: the feet stay on the treads",
            "Escalier : les pieds se posent sur les marches",
        ),
        "parkour.hint.step" to TemplateText(
            "Step up: walk (no $SPRINT) into the step",
            "Marche haute : marchez vers la marche (sans $SPRINT)",
        ),
        "parkour.hint.step${ActionPlaceholders.GAMEPAD_SUFFIX}" to TemplateText(
            "Step up: walk into the step, pushing $ALONG only a little",
            "Marche haute : marchez vers la marche, $ALONG à peine poussé",
        ),
        "parkour.hint.wallrun" to TemplateText(
            "Wall run: run at the red wall and press $JUMP 1 to 3 m before it",
            "Course au mur : courez vers le mur rouge et appuyez sur $JUMP 1 à 3 m avant",
        ),
        "parkour.hint.ledge" to TemplateText(
            "Ledge: walk to the wall, $JUMP to grab, then $JUMP again to climb up",
            "Rebord : allez au mur, $JUMP pour s'agripper, puis encore $JUMP pour grimper",
        ),
        "parkour.hint.drop" to TemplateText(
            "Drop: grab the green wall, then $CROUCH to let go; grab again and climb",
            "Descente : agrippez le mur vert, $CROUCH pour lâcher ; agrippez-le encore et grimpez",
        ),
        "parkour.hint.shimmy" to TemplateText(
            "Low roof: grab the wall, shimmy right ($SIDEWAYS) to the open end, then climb",
            "Toit bas : agrippez le mur, longez-le à droite ($SIDEWAYS) jusqu'à l'ouverture, puis grimpez",
        ),
        "parkour.hint.climb" to TemplateText(
            "Climbing wall: $JUMP at it, $ALONG climbs up and down, $CROUCH lets go",
            "Mur d'escalade : $JUMP devant le mur, $ALONG pour monter et descendre, $CROUCH pour lâcher",
        ),
        "parkour.hint.ladder" to TemplateText(
            "Ladder: walk into the yellow ladder, $ALONG to climb, then run off the far side: a roll",
            "Échelle : avancez dans l'échelle jaune, $ALONG pour grimper, puis courez dans le vide : roulade",
        ),
        "parkour.hint.pool" to TemplateText(
            "Pool: run and jump in to dive, swim across, $JUMP at the far edge to climb out",
            "Bassin : courez et sautez pour plonger, nagez, puis $JUMP au bord opposé pour sortir",
        ),
        "parkour.hint.slide" to TemplateText(
            "Slide: run ($SPRINT) and press $CROUCH to slide under the purple bar",
            "Glissade : courez ($SPRINT) et appuyez sur $CROUCH pour glisser sous la barre violette",
        ),
        "parkour.hint.crawl" to TemplateText(
            "Crawl: hold $CROUCH and crawl through the low tunnel",
            "Tunnel : maintenez $CROUCH et rampez dans le tunnel bas",
        ),
        "parkour.hint.balance" to TemplateText(
            "Balance: walk the narrow beam over the pit",
            "Équilibre : marchez sur la poutre étroite au-dessus du vide",
        ),
        "parkour.hint.pole" to TemplateText(
            "Pole: $JUMP at the pole, $ALONG climbs, $CROUCH slides down, $JUMP leaps off",
            "Poteau : $JUMP devant, $ALONG pour grimper, $CROUCH pour descendre, $JUMP pour s'élancer",
        ),
        "parkour.hint.bars" to TemplateText(
            "Monkey bars: jump under the bars to catch them, $ALONG moves along, $CROUCH lets go",
            "Barres : sautez dessous pour les attraper, $ALONG pour avancer, $CROUCH pour lâcher",
        ),
        "parkour.hint.swing" to TemplateText(
            "Swing: run and jump at the bar, $ALONG pumps, $JUMP lets go at the top of the swing",
            "Balançoire : courez et sautez à la barre, $ALONG pour l'élan, $JUMP pour lâcher en haut",
        ),
        "parkour.hint.sidewall" to TemplateText(
            "Wall run: run along the red wall on your right and jump beside it, $JUMP kicks off",
            "Course au mur : longez le mur rouge à droite et sautez à côté, $JUMP pour s'en éloigner",
        ),
        "parkour.hint.goal" to TemplateText("Reach the yellow pad", "Atteignez le pad jaune"),
    )

    override val id = ID
    override val category = TemplateCategory.SAMPLE
    override val icon = Icons.USER
    override val sceneNames = listOf(SCENE_NAME)
    override val pauseMenu = TemplatePauseMenu.ARCADE

    override val instructions = TemplateInstructions(
        "Try each station's move and reach the yellow pad",
        "Essayez le mouvement de chaque station, puis le pad jaune",
        listOf(
            InstructionLine("move", listOf(CharacterActions.MOVE_Y, CharacterActions.MOVE_X), "move, shimmy", "se déplacer, longer"),
            InstructionLine("run", listOf(CharacterActions.SPRINT), "run", "courir"),
            InstructionLine("jump", listOf(CharacterActions.JUMP), "jump, vault, grab, climb",
                "sauter, franchir, s'agripper, grimper"),
            InstructionLine("drop", listOf(CharacterActions.CROUCH), "crouch, slide, crawl, let go",
                "s'accroupir, glisser, ramper, lâcher prise"),
            InstructionLine("lab", listOf(ParkourLabTexts.PREVIOUS, ParkourLabTexts.NEXT),
                "test area, station by station", "zone de test, poste par poste"),
            InstructionLine("lab_row", ParkourLabTexts.firstAndLastRow,
                "test area: rows 1 to ${ParkourLab.ROWS.size}", "zone de test : rangées 1 à ${ParkourLab.ROWS.size}"),
            InstructionLine("lab_open", listOf(ParkourLabTexts.OPEN),
                "test lines, yard, start", "lignes de test, cour, départ"),
            InstructionLine("restart", listOf(RESTART_ACTION), "restart", "recommencer"),
        ),
    )
    override val ownFiles = listOf(
        "Assets/Scripts/$SCRIPT_FILE", "Assets/Scripts/${ParkourLab.SCRIPT_FILE}", ProjectActionSet.DEFAULT_PATH,
    ) + ParkourTiles.PATHS

    override val inputActions = ProjectActionSet(
        actions = listOf(
            buttonAction(RESTART_ACTION, "Restart", "Parkour", listOf(Keys.R), listOf(GamepadConstants.BUTTON_Y)),
        ) + ParkourLabTexts.actions,
    )

    override fun writeFiles(ctx: TemplateContext) {
        val scripts = mapOf(SCRIPT_FILE to SCRIPT_RESOURCE, ParkourLab.SCRIPT_FILE to ParkourLab.SCRIPT_RESOURCE,
            ParkourLab.MOVER_FILE to ParkourLab.MOVER_RESOURCE)
        scripts.forEach { (file, resource) ->
            val script = File(ctx.assetsDir, "Scripts/$file").also { it.parentFile.mkdirs() }
            val input = ParkourTemplate::class.java.getResourceAsStream(resource) ?: error("Missing resource $resource")
            input.use { source -> script.outputStream().use { source.copyTo(it) } }
        }
        ParkourTiles.write(ctx.assetsDir)
        TemplateStrings.write(ctx.assetsDir, strings + ParkourLabTexts.strings)
        ParkourLabScenarios.write(ctx.projectDir)
    }

    override fun buildScenes(ctx: TemplateContext, prefabs: PrefabsGenerator): List<Scene> =
        listOf(course(prefabs, File(ctx.assetsDir, "Scripts").absolutePath))

    override fun configure(project: Project) {
        project.description = "Parkour arena: one station per traversal move (vault, step up, wall run, ledge, drop, " +
            "shimmy, climbing wall, ladder and roll, pool, slide, crawl, balance beam, pole, monkey bars, swing, " +
            "side wall run)"
    }

    private fun box(b: CourseBox, glow: Float = 0f) = GameObject(b.name)
        .addComponent(Transform(b.center, b.half))
        .addComponent(RenderComponent(`3dModel`(EngineDefaults.Models.CUBE), Material(
            baseColor = Vector4f(b.color), roughnessFactor = 0.8f, emissiveFactor = Vector3f(b.color.x, b.color.y, b.color.z).mul(glow),
            surface = b.surface,
        )))

    private fun solid(b: CourseBox) = box(b).addComponent(RigidBody3D(0f, BodyType.Static).also { it.friction = 1f })
        .addComponent(BoxCollider3D(Vector3f(1f)))
        .also { go -> b.climb?.let { go.addComponent(ClimbableComponent(it)) } }

    private fun pool() = GameObject(POOL)
        .addComponent(Transform(Vector3f(0f, POOL_SURFACE, (POOL_NEAR_Z + POOL_FAR_Z) / 2f)))
        .addComponent(WaterComponent(
            sizeX = 2f * HALF_WIDTH, sizeZ = POOL_NEAR_Z - POOL_FAR_Z, depth = POOL_DEPTH, waves = WaterPreset.CALM_POOL.waves(),
            windDrivenWaves = true, material = WaterMaterials.POOL,
        ))

    private fun text(name: String, key: String, y: Float, size: Float, color: Vector4f = Vector4f(1f), anchorX: Float = 0.5f, x: Float = 0f) =
        GameObject(name)
            .addComponent(UIElementComponent().placed(anchorX, 0f, x, y, 1600f, size * 1.4f))
            .addComponent(UITextComponent(key, emptyList(), Vector4f(color), size, alignX = anchorX))

    private fun hud() = GameObject("Hud").addComponent(UICanvasComponent()).also {
        it.addChild(text("TimeText", "parkour.time", 30f, 44f, YELLOW, anchorX = 0f, x = 40f)
            .also { t -> t.requireComponent<UITextComponent>().args = listOf("0:00.0") })
        it.addChild(text("BestText", "parkour.best", 90f, 34f, anchorX = 0f, x = 40f)
            .also { t -> t.requireComponent<UITextComponent>().args = listOf("-") })
        it.addChild(text("HintText", "parkour.ready", 160f, 36f, Vector4f(0.85f, 0.95f, 1f, 1f)).onPanel(1440f))
        it.addChild(text("LabTitle", "parkour.ready", 160f, 36f, YELLOW).onPanel(1000f))
        it.addChild(text("LabExpect", "parkour.ready", 160f + 36f * 1.4f, 30f).onPanel(1000f))
    }

    private val runnerClips get() = listOf(
        EngineDefaults.Animations.IDLE_0, EngineDefaults.Animations.RUNNING, EngineDefaults.Animations.JUMP,
        EngineDefaults.Animations.FALLING_IDLE,
        EngineDefaults.Animations.LANDING,
    ) + (RUNNER_PARKOUR_CLIPS + RUNNER_SWIM_CLIPS).map(MixamoParkourClips::reference) +
        CrouchClips.SPECS.map { it.reference } + MixamoParkourClips.OWN_STATE_CLIPS.values

    fun course(prefabs: PrefabsGenerator, scripts: String? = null): Scene {
        val scene = Scene(SCENE_NAME)
        scene.addComponent(EnvironmentComponent(
            skyTexture = Texture(filePath = EngineDefaults.Textures.SKY_HDRI), fogColor = Vector3f(HAZE),
            fogMode = FogMode.EXP2, fogDensity = 0.012f, fogHeightFalloff = 0.02f,
        ))
            .addComponent(ScenePhysicsComponent())
        scene.addChild(SceneSun.create())
        COURSE.forEach { box ->
            scene.addChild(if (box.color == FLOOR) ParkourLabParts.floor(box.slab) else solid(box))
        }
        if (scripts != null) scene.addChild(ParkourTiles.ground())
        scene.addChild(ParkourLabScene.build(scripts?.let { File(it, ParkourLab.SCRIPT_FILE).path }))
        scene.addChild(pool())
        val goalMin = Vector3f(-GOAL_HALF, 0f, GOAL_Z - GOAL_HALF)
        val goalMax = Vector3f(GOAL_HALF, 0.04f, GOAL_Z + GOAL_HALF)
        scene.addChild(box(CourseBox(GOAL, goalMin, goalMax, YELLOW), glow = 1.2f))

        val walking = EngineDefaults.Animations.WALKING
        scene.addChild(prefabs.spawnAnimatedCharacter(RUNNER, START, walking, runnerClips).apply {
            getComponent<Transform>()?.rotation?.y = 180f
            addComponent(CharacterBody3D(radius = RUNNER_RADIUS, height = RUNNER_HEIGHT - 2f * RUNNER_RADIUS, mass = RUNNER_MASS))
            addComponent(InputStateComponent(source = InputSource.LOCAL))
            addComponent(PlayerController().apply { waterResponse = WaterResponse.SWIM })
            addComponent(SwimComponent())
            addComponent(GroundStateComponent())
            addComponent(LocomotionComponent().apply {
                animations = animations + mapOf("IDLE" to "idle_0", LandingMath.ROLL to "roll_to_run",
                    LandingMath.HARD_LAND to "hard landing", PushOff.RUN_LEFT_KNEE to "push_off_left",
                    PushOff.RUN_RIGHT_KNEE to "push_off_right")
                rotationSpeed = RUNNER_TURN_RATE
                jumpBufferTime = PRESS_MEMORY
                postureTuning.slideBufferTime = PRESS_MEMORY
            })
            addComponent(CharacterAnimationComponent())
            addComponent(FootIkComponent())
            addComponent(TraversalComponent().apply {
                animations = animations + mapOf(TraversalState.SHIMMY.name to "shimmy_right",
                    TraversalState.SWING.name to "monkey_bars")
                autoVaultSpeed = RUNNER_AUTO_VAULT_SPEED
                bands.vaultLandingDistance = VAULT_LANDING
                ledgeTuning.climbDurationSec = CLIMB_UP_SECONDS
                ledgeTuning.shimmySpeed = SHIMMY_SPEED
            })
            addComponent(IkSetup(IkPreset.PARKOUR.chains.toMutableList()))
        })
        scene.addChild(
            GameObject(CAMERA).addComponent(CameraComponent(isDefault = true))
                .addComponent(Transform(Vector3f(START).add(0f, 2.5f, 4.5f)))
                .addComponent(FollowCameraComponent(targetName = RUNNER, distance = 4.5f, pitch = 15f))
        )
        scene.addChild(hud())
        if (scripts != null) {
            scene.addChild(GameObject(CONTROLLER).addComponent(ScriptComponent(File(scripts, SCRIPT_FILE).path)))
        }
        return scene
    }
}

private infix fun ParkourTemplate.CourseBox.of(surface: String) = copy(surface = surface)

private fun GameObject.onPanel(width: Float) = apply {
    requireComponent<UIElementComponent>().width = width
    addComponent(UIImageComponent(tint = Vector4f(0.04f, 0.05f, 0.08f, 0.78f)))
}
