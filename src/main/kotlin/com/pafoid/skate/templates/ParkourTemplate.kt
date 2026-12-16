package com.pafoid.skate.templates

import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.project.ProjectLayout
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
import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.gameplay.WaterResponse
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import org.joml.Vector3f
import org.joml.Vector4f
import java.io.File

/**
 * The "Parkour" template: an on-foot runner on a 20 m wide course along -Z with one labelled station per traversal move
 * the engine supports (see [STATIONS]). Every station spans the course, so each must be crossed, with its own move or
 * with another that fits (a ledge can be grabbed or run up). The pool needs swimming, so the runner swims
 * (`WaterResponse.SWIM`).
 *
 * The runner and camera use engine components only; the script `Assets/Scripts/course.kts` on `CourseController` only
 * times the run, shows the hint for the station ahead and puts the runner back at the start (R, or a fall).
 */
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

    /** Half the course's width (m): every station spans it. */
    const val HALF_WIDTH = 10f
    const val RUNNER_MASS = 80f
    const val RUNNER_HEIGHT = 1.82f
    const val RUNNER_RADIUS = 0.25f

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

    /** Near faces (z) of the stations, from the start. */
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
    /** The low roof over the shimmy wall's top leaves this much open at its +X end (the runner's right). */
    const val SHIMMY_OPEN_WIDTH = 1.5f
    /** Gap between the shimmy wall's top and the roof: too low to stand, enough for the hands. */
    const val ROOF_GAP = 1.2f
    const val CLIMB_WALL_Z = -94f
    const val CLIMB_WALL_HEIGHT = 3.2f
    const val LADDER_Z = -106f
    const val LADDER_HEIGHT = 2.6f
    const val LADDER_HALF_WIDTH = 0.3f
    const val LADDER_THICKNESS = 0.1f
    const val POOL_NEAR_Z = -118f
    const val POOL_FAR_Z = -130f
    /** The water's surface is this far under the floor's top: a treading swimmer reaches the far edge. */
    const val POOL_FREEBOARD = 0.3f
    const val POOL_DEPTH = 3f
    const val GOAL_Z = -140f
    const val GOAL_HALF = 1.5f
    const val FLOOR_START_Z = 5f
    const val FLOOR_END_Z = -146f

    /** A static axis-aligned box of the course, [min] to [max] in world metres; [climb] marks it climbable. */
    data class CourseBox(
        val name: String, val min: Vector3f, val max: Vector3f, val color: Vector4f, val climb: ClimbKind? = null,
    ) {
        val center: Vector3f get() = Vector3f(min).add(max).mul(0.5f)
        val half: Vector3f get() = Vector3f(max).sub(min).mul(0.5f)
    }

    /** A labelled station: the [move] it is built for, the [obstacle] to look for and its near face [faceZ]. */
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
    )

    private val FLOOR = Vector4f(0.5f, 0.52f, 0.56f, 1f)
    private val ORANGE = Vector4f(0.85f, 0.5f, 0.2f, 1f)
    private val STONE = Vector4f(0.6f, 0.58f, 0.52f, 1f)
    private val BLUE = Vector4f(0.35f, 0.55f, 0.75f, 1f)
    private val GREEN = Vector4f(0.35f, 0.65f, 0.4f, 1f)
    private val RED = Vector4f(0.75f, 0.35f, 0.3f, 1f)
    private val BROWN = Vector4f(0.55f, 0.4f, 0.3f, 1f)
    private val ROOF = Vector4f(0.3f, 0.3f, 0.36f, 1f)
    private val YELLOW = Vector4f(1f, 0.85f, 0.1f, 1f)
    private val TILE = Vector4f(0.75f, 0.85f, 0.88f, 1f)

    private fun across(name: String, zNear: Float, depth: Float, bottom: Float, top: Float, color: Vector4f, climb: ClimbKind? = null) =
        CourseBox(name, Vector3f(-HALF_WIDTH, bottom, zNear - depth), Vector3f(HALF_WIDTH, top, zNear), color, climb)

    private const val POOL_WALL = 0.5f
    val POOL_SURFACE: Float get() = -POOL_FREEBOARD
    val POOL_BOTTOM: Float get() = POOL_SURFACE - POOL_DEPTH

    val COURSE: List<CourseBox> = buildList {
        add(CourseBox("Floor", Vector3f(-HALF_WIDTH, -0.5f, POOL_NEAR_Z), Vector3f(HALF_WIDTH, 0f, FLOOR_START_Z), FLOOR))
        add(CourseBox("Floor beyond the pool", Vector3f(-HALF_WIDTH, -0.5f, FLOOR_END_Z), Vector3f(HALF_WIDTH, 0f, POOL_FAR_Z), FLOOR))
        add(across(VAULT, VAULT_Z, VAULT_DEPTH, 0f, VAULT_HEIGHT, ORANGE))
        var z = STAIRS_Z
        for (i in 1 until STAIRS_STEPS) {
            add(across("$STAIRS up $i", z, STAIRS_TREAD, 0f, i * STAIRS_RISER, STONE)); z -= STAIRS_TREAD
        }
        add(across("$STAIRS landing", z, STAIRS_LANDING, 0f, STAIRS_STEPS * STAIRS_RISER, STONE)); z -= STAIRS_LANDING
        for (i in STAIRS_STEPS - 1 downTo 1) {
            add(across("$STAIRS down $i", z, STAIRS_TREAD, 0f, i * STAIRS_RISER, STONE)); z -= STAIRS_TREAD
        }
        add(across(STEP_UP, STEP_UP_Z, STEP_UP_DEPTH, 0f, STEP_UP_HEIGHT, STONE))
        add(across(WALL_RUN, WALL_RUN_Z, WALL_DEPTH, 0f, WALL_HEIGHT, RED))
        add(across(LEDGE, LEDGE_Z, WALL_DEPTH, 0f, WALL_HEIGHT, BLUE))
        add(across(DROP, DROP_Z, DROP_DEPTH, 0f, DROP_HEIGHT, GREEN))
        add(across(SHIMMY_WALL, SHIMMY_WALL_Z, WALL_DEPTH, 0f, WALL_HEIGHT, BLUE))
        add(CourseBox(SHIMMY_ROOF,
            Vector3f(-HALF_WIDTH, WALL_HEIGHT + ROOF_GAP, SHIMMY_WALL_Z - WALL_DEPTH),
            Vector3f(HALF_WIDTH - SHIMMY_OPEN_WIDTH, WALL_HEIGHT + ROOF_GAP + 0.2f, SHIMMY_WALL_Z), ROOF))
        add(across(CLIMB_WALL, CLIMB_WALL_Z, WALL_DEPTH, 0f, CLIMB_WALL_HEIGHT, BROWN, ClimbKind.WALL))
        add(across(LADDER_PLATFORM, LADDER_Z - LADDER_THICKNESS, WALL_DEPTH, 0f, LADDER_HEIGHT, STONE))
        add(CourseBox(LADDER, Vector3f(-LADDER_HALF_WIDTH, 0f, LADDER_Z - LADDER_THICKNESS), Vector3f(LADDER_HALF_WIDTH, LADDER_HEIGHT, LADDER_Z),
            YELLOW, ClimbKind.LADDER))
        val poolBottom = POOL_BOTTOM
        add(CourseBox("Pool floor", Vector3f(-HALF_WIDTH - POOL_WALL, poolBottom - POOL_WALL, POOL_FAR_Z - POOL_WALL),
            Vector3f(HALF_WIDTH + POOL_WALL, poolBottom, POOL_NEAR_Z + POOL_WALL), TILE))
        add(CourseBox("Pool near wall", Vector3f(-HALF_WIDTH, poolBottom, POOL_NEAR_Z), Vector3f(HALF_WIDTH, -0.5f, POOL_NEAR_Z + POOL_WALL), TILE))
        add(CourseBox(POOL_EDGE, Vector3f(-HALF_WIDTH, poolBottom, POOL_FAR_Z - POOL_WALL), Vector3f(HALF_WIDTH, -0.5f, POOL_FAR_Z), TILE))
        add(CourseBox("Pool left wall", Vector3f(-HALF_WIDTH - POOL_WALL, poolBottom, POOL_FAR_Z - POOL_WALL),
            Vector3f(-HALF_WIDTH, 0f, POOL_NEAR_Z + POOL_WALL), TILE))
        add(CourseBox("Pool right wall", Vector3f(HALF_WIDTH, poolBottom, POOL_FAR_Z - POOL_WALL),
            Vector3f(HALF_WIDTH + POOL_WALL, 0f, POOL_NEAR_Z + POOL_WALL), TILE))
    }

    val START: Vector3f get() = Vector3f(0f, 0.05f, 0f)

    private val strings = listOf(
        "parkour.time=Time  %s",
        "parkour.best=Best  %s",
        "parkour.ready=Run to start the clock",
        "parkour.finished=Finished in %s!  {action:$RESTART_ACTION} to run again",
        "parkour.hint.vault=Vault: run into the box (or jump close to it)",
        "parkour.hint.stairs=Stairs: the feet stay on the treads",
        "parkour.hint.step=Step up: walk (no Shift) into the step",
        "parkour.hint.wallrun=Wall run: run at the red wall and press Space 1 to 3 m before it",
        "parkour.hint.ledge=Ledge: walk to the wall, Space to grab, then W or Space to climb up",
        "parkour.hint.drop=Drop: grab the green wall, then Ctrl (or S) to let go; grab again and climb",
        "parkour.hint.shimmy=Low roof: grab the wall, shimmy right with D to the open end, then climb",
        "parkour.hint.climb=Climbing wall: Space at it, W climbs up, S down, Ctrl lets go",
        "parkour.hint.ladder=Ladder: walk into the yellow ladder in the middle, W to climb",
        "parkour.hint.pool=Pool: run and jump in to dive, swim across, Space at the far edge to climb out",
        "parkour.hint.goal=Reach the yellow pad",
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
            InstructionLine("jump", listOf(CharacterActions.JUMP), "jump, vault, grab, climb", "sauter, franchir, s'agripper, grimper"),
            InstructionLine("drop", listOf(CharacterActions.CROUCH), "let go", "lâcher prise"),
            InstructionLine("restart", listOf(RESTART_ACTION), "restart", "recommencer"),
        ),
    )
    override val ownFiles = listOf("Assets/Scripts/$SCRIPT_FILE", ProjectActionSet.DEFAULT_PATH)

    /** The runner itself moves with the engine's character actions; the course script only restarts. */
    override val inputActions = ProjectActionSet(
        actions = listOf(
            buttonAction(RESTART_ACTION, "Restart", "Parkour", listOf(Keys.R), listOf(GamepadConstants.BUTTON_Y)),
        ),
    )

    override fun writeFiles(ctx: TemplateContext) {
        val script = File(ctx.assetsDir, "Scripts/$SCRIPT_FILE").also { it.parentFile.mkdirs() }
        val input = ParkourTemplate::class.java.getResourceAsStream(SCRIPT_RESOURCE) ?: error("Missing resource $SCRIPT_RESOURCE")
        input.use { source -> script.outputStream().use { source.copyTo(it) } }
        File(ctx.assetsDir, ProjectLayout.STRINGS_FILE).appendText(strings.joinToString("\n", postfix = "\n"))
    }

    override fun buildScenes(ctx: TemplateContext, prefabs: PrefabsGenerator): List<Scene> =
        listOf(course(prefabs, File(ctx.assetsDir, "Scripts/$SCRIPT_FILE").absolutePath))

    override fun configure(project: Project) {
        project.description = "Parkour arena: one station per traversal move (vault, step up, wall run, ledge, drop, shimmy, climbing wall, ladder, pool)"
    }

    private fun box(b: CourseBox, glow: Float = 0f) = GameObject(b.name)
        .addComponent(Transform(b.center, b.half))
        .addComponent(RenderComponent(`3dModel`(EngineDefaults.Models.CUBE), Material(
            baseColor = Vector4f(b.color), roughnessFactor = 0.8f, emissiveFactor = Vector3f(b.color.x, b.color.y, b.color.z).mul(glow),
        )))

    // The cube model spans -1..1, scaled by the half extents; Bullet scales the unit box collider with the transform.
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
        it.addChild(text("TimeText", "parkour.time", 30f, 44f, YELLOW, anchorX = 0f, x = 40f).also { t -> t.getComponent<UITextComponent>()!!.args = listOf("0:00.0") })
        it.addChild(text("BestText", "parkour.best", 90f, 34f, anchorX = 0f, x = 40f).also { t -> t.getComponent<UITextComponent>()!!.args = listOf("-") })
        it.addChild(text("HintText", "parkour.ready", 160f, 36f, Vector4f(0.85f, 0.95f, 1f, 1f)))
    }

    fun course(prefabs: PrefabsGenerator, scriptPath: String? = null): Scene {
        val scene = Scene(SCENE_NAME)
        scene.addComponent(EnvironmentComponent(skyTexture = Texture(filePath = EngineDefaults.Textures.SKY_HDRI), renderFog = false))
            .addComponent(ScenePhysicsComponent())
        scene.children.add(SceneSun.create())
        COURSE.forEach { scene.children.add(solid(it)) }
        scene.children.add(pool())
        scene.children.add(box(CourseBox(GOAL, Vector3f(-GOAL_HALF, 0f, GOAL_Z - GOAL_HALF), Vector3f(GOAL_HALF, 0.04f, GOAL_Z + GOAL_HALF), YELLOW), glow = 1.2f))

        val clips = listOf(EngineDefaults.Animations.IDLE_0, EngineDefaults.Animations.RUNNING, EngineDefaults.Animations.JUMP, EngineDefaults.Animations.FALLING_IDLE)
        scene.children.add(prefabs.spawnAnimatedCharacter(RUNNER, START, EngineDefaults.Animations.WALKING, clips).apply {
            getComponent<Transform>()?.rotation?.y = 180f
            // An upright capsule: a box rigid body tipped over, caught on edges and stuck to walls by friction.
            addComponent(CharacterBody3D(radius = RUNNER_RADIUS, height = RUNNER_HEIGHT - 2f * RUNNER_RADIUS, mass = RUNNER_MASS))
            addComponent(InputStateComponent(source = InputSource.LOCAL))
            addComponent(PlayerController().apply { waterResponse = WaterResponse.SWIM })
            addComponent(SwimComponent())
            addComponent(GroundStateComponent())
            addComponent(LocomotionComponent().apply { animations = animations + ("IDLE" to "idle_0") })
            addComponent(CharacterAnimationComponent())
            addComponent(FootIkComponent())
            addComponent(TraversalComponent())
        })
        scene.children.add(
            GameObject(CAMERA).addComponent(CameraComponent(isDefault = true))
                .addComponent(Transform(Vector3f(START).add(0f, 2.5f, 4.5f)))
                .addComponent(FollowCameraComponent(targetName = RUNNER, distance = 4.5f, pitch = 15f))
        )
        scene.children.add(hud())
        if (scriptPath != null) scene.children.add(GameObject(CONTROLLER).addComponent(ScriptComponent(scriptPath)))
        return scene
    }
}
