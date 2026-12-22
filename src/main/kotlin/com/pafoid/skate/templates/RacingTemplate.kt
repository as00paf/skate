package com.pafoid.skate.templates

import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.project.Project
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
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.VehicleWheelComponent
import com.pafoid.skate.engine.ecs.components.WheelConfig
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionKind
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.ProjectAction
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import org.joml.Vector3f
import org.joml.Vector4f
import java.io.File
import kotlin.math.cos
import kotlin.math.sin

/**
 * Each gate is an empty object on the centre line turned so its local +Z is the driving direction, so moving or
 * turning a gate in the editor moves the checkpoint. The car's root is not scaled, so the wheel children are not
 * skewed.
 */
object RacingTemplate : ProjectTemplate {
    const val ID = "racing"
    const val SCENE_NAME = "Racing"
    const val CAR = "Car"
    const val CAR_BODY = "Body"
    const val CAMERA = "Camera"
    const val CONTROLLER = "RaceController"
    const val GATE_PREFIX = "Gate_"
    const val SCRIPT_FILE = "race.kts"
    const val SCRIPT_RESOURCE = "/templates/racing/race.kts"

    const val DRIVE_ACTION = "racing.drive"
    const val STEER_ACTION = "racing.steer"
    const val RESET_ACTION = "racing.reset"
    const val HANDBRAKE_ACTION = "racing.handbrake"

    const val LAPS = 3

    /** Metres. */
    const val CENTER_HALF_X = 20f
    const val CENTER_HALF_Z = 50f
    const val TRACK_HALF_WIDTH = 6f
    const val WALL_HEIGHT = 1f
    const val WALL_THICKNESS = 0.5f
    const val INFIELD_HEIGHT = 1f
    /** Half the side of the 45° block that cuts each outer corner. */
    const val CORNER_CUT_HALF = 3.5f
    const val GATE_HEIGHT = 5f

    /** The default `VehicleComponent` drivetrain is tuned for these half extents (m) and mass (kg). */
    val CAR_HALF_EXTENTS: Vector3f get() = Vector3f(0.9f, 0.3f, 2f)
    const val CAR_MASS = 1500f
    const val START_BEHIND_LINE = 8f
    const val START_HEIGHT = 1.2f
    /** The engine cylinder stands on Y: this puts its axle on the car's X axis. */
    val WHEEL_REST_ROTATION: Vector3f get() = Vector3f(0f, 0f, 90f)
    val START: Vector3f get() = Vector3f(CENTER_HALF_X, START_HEIGHT, -START_BEHIND_LINE)

    /** Yaw in degrees: 0 drives toward +Z, 90 toward +X. */
    data class Gate(val name: String, val x: Float, val z: Float, val yaw: Float) {
        val direction: Pair<Float, Float> get() = Math.toRadians(yaw.toDouble()).let { sin(it).toFloat() to cos(it).toFloat() }
    }

    /** Driving order is anticlockwise from above. */
    val GATES: List<Gate> = listOf(
        Gate("${GATE_PREFIX}0", CENTER_HALF_X, 0f, 0f),
        Gate("${GATE_PREFIX}1", 0f, CENTER_HALF_Z, -90f),
        Gate("${GATE_PREFIX}2", -CENTER_HALF_X, 0f, 180f),
        Gate("${GATE_PREFIX}3", 0f, -CENTER_HALF_Z, 90f),
    )

    data class TrackBox(
        val name: String, val center: Vector3f, val half: Vector3f, val color: Vector4f, val yaw: Float = 0f,
        val surface: String = SurfaceTypes.CONCRETE.id,
    )

    private val ASPHALT = Vector4f(0.22f, 0.23f, 0.25f, 1f)
    private val GRASS = Vector4f(0.3f, 0.55f, 0.25f, 1f)
    private val WALL = Vector4f(0.85f, 0.85f, 0.88f, 1f)
    private val RED = Vector4f(0.85f, 0.15f, 0.12f, 1f)
    private val YELLOW = Vector4f(1f, 0.85f, 0.1f, 1f)
    private val WHITE = Vector4f(0.95f, 0.95f, 0.95f, 1f)
    private val CAR_PAINT = Vector4f(0.9f, 0.2f, 0.15f, 1f)
    private val TYRE = Vector4f(0.08f, 0.08f, 0.08f, 1f)

    private val OUTER_X get() = CENTER_HALF_X + TRACK_HALF_WIDTH
    private val OUTER_Z get() = CENTER_HALF_Z + TRACK_HALF_WIDTH

    val TRACK: List<TrackBox> = buildList {
        val margin = 20f
        add(TrackBox("Ground", Vector3f(0f, -0.5f, 0f), Vector3f(OUTER_X + margin, 0.5f, OUTER_Z + margin), ASPHALT,
            surface = SurfaceTypes.ASPHALT.id))
        add(TrackBox("Infield",
            Vector3f(0f, INFIELD_HEIGHT / 2f, 0f),
            Vector3f(CENTER_HALF_X - TRACK_HALF_WIDTH, INFIELD_HEIGHT / 2f, CENTER_HALF_Z - TRACK_HALF_WIDTH), GRASS,
            surface = SurfaceTypes.GRASS.id))
        val t = WALL_THICKNESS / 2f
        val h = WALL_HEIGHT / 2f
        add(TrackBox("Wall_East", Vector3f(OUTER_X + t, h, 0f), Vector3f(t, h, OUTER_Z + 2 * t), WALL))
        add(TrackBox("Wall_West", Vector3f(-OUTER_X - t, h, 0f), Vector3f(t, h, OUTER_Z + 2 * t), WALL))
        add(TrackBox("Wall_North", Vector3f(0f, h, OUTER_Z + t), Vector3f(OUTER_X, h, t), WALL))
        add(TrackBox("Wall_South", Vector3f(0f, h, -OUTER_Z - t), Vector3f(OUTER_X, h, t), WALL))
        listOf(1f to 1f, -1f to 1f, -1f to -1f, 1f to -1f).forEachIndexed { i, (sx, sz) ->
            add(TrackBox("Corner_$i", Vector3f(sx * OUTER_X, h, sz * OUTER_Z), Vector3f(CORNER_CUT_HALF, h, CORNER_CUT_HALF), RED, yaw = 45f))
        }
    }

    const val PATCH_TOP = 0.005f
    const val PATCH_LENGTH = 8f

    val SURFACE_STRIP: List<TrackBox> = listOf(
        Triple(SurfaceTypes.CONCRETE, 34f, Vector4f(0.62f, 0.62f, 0.62f, 1f)),
        Triple(SurfaceTypes.DIRT, 24f, Vector4f(0.51f, 0.35f, 0.2f, 1f)),
        Triple(SurfaceTypes.GRAVEL, 14f, Vector4f(0.71f, 0.63f, 0.55f, 1f)),
        Triple(SurfaceTypes.GRASS, -6f, Vector4f(0.24f, 0.6f, 0.24f, 1f)),
        Triple(SurfaceTypes.SAND, -16f, Vector4f(0.94f, 0.82f, 0.51f, 1f)),
        Triple(SurfaceTypes.SNOW, -26f, Vector4f(0.95f, 0.97f, 1f, 1f)),
        Triple(SurfaceTypes.WATER, -36f, Vector4f(0.12f, 0.39f, 0.9f, 1f)),
    ).map { (surface, z, color) ->
        val half = 0.25f
        val name = "Surface_${surface.id.replaceFirstChar { it.uppercase() }}"
        TrackBox(name, Vector3f(-CENTER_HALF_X, PATCH_TOP - half, z), Vector3f(TRACK_HALF_WIDTH, half, PATCH_LENGTH / 2f),
            color, surface = surface.id)
    }

    private val strings = listOf(
        "racing.lap=Lap  %s / %s",
        "racing.time=Time  %s",
        "racing.last=Last lap  %s",
        "racing.best=Best lap  %s",
        "racing.speed=%s km/h",
        "racing.ready=Drive through the start line to start the clock",
        "racing.next=Next: the yellow gate",
        "racing.finished=Finished in %s!  Best lap %s.  {action:$RESET_ACTION} to race again",
    )

    override val id = ID
    override val category = TemplateCategory.SAMPLE
    override val icon = Icons.CLOCK
    override val sceneNames = listOf(SCENE_NAME)
    override val pauseMenu = TemplatePauseMenu.ARCADE

    override val instructions = TemplateInstructions(
        "Drive three laps through the yellow gates, fast",
        "Faites trois tours en passant les portes jaunes, vite",
        listOf(
            InstructionLine("drive", listOf(DRIVE_ACTION), "throttle, brake, reverse", "accélérer, freiner, reculer"),
            InstructionLine("steer", listOf(STEER_ACTION), "steer", "tourner"),
            InstructionLine("handbrake", listOf(HANDBRAKE_ACTION), "hand brake", "frein à main"),
            InstructionLine("restart", listOf(RESET_ACTION), "restart", "recommencer"),
        ),
    )
    override val ownFiles = listOf("Assets/Scripts/$SCRIPT_FILE", ProjectActionSet.DEFAULT_PATH)

    override val inputActions = ProjectActionSet(
        actions = listOf(
            ProjectAction(
                id = DRIVE_ACTION, name = "Drive", category = "Racing", kind = ActionKind.AXIS,
                defaults = listOf(
                    ActionBinding.Key(Keys.W), ActionBinding.Key(Keys.S, -1f),
                    ActionBinding.Key(Keys.UP), ActionBinding.Key(Keys.DOWN, -1f),
                    ActionBinding.GamepadAxis(GamepadConstants.AXIS_RIGHT_TRIGGER),
                    ActionBinding.GamepadAxis(GamepadConstants.AXIS_LEFT_TRIGGER, -1f),
                ),
            ),
            ProjectAction(
                id = STEER_ACTION, name = "Steer", category = "Racing", kind = ActionKind.AXIS,
                defaults = listOf(
                    ActionBinding.Key(Keys.D), ActionBinding.Key(Keys.A, -1f),
                    ActionBinding.Key(Keys.RIGHT), ActionBinding.Key(Keys.LEFT, -1f),
                    ActionBinding.GamepadAxis(GamepadConstants.AXIS_LEFT_X),
                ),
            ),
            ProjectAction(
                id = HANDBRAKE_ACTION, name = "Hand brake", category = "Racing",
                defaults = listOf(ActionBinding.Key(Keys.SPACE), ActionBinding.GamepadButton(GamepadConstants.BUTTON_B)),
            ),
            ProjectAction(
                id = RESET_ACTION, name = "Restart", category = "Racing",
                defaults = listOf(ActionBinding.Key(Keys.R), ActionBinding.GamepadButton(GamepadConstants.BUTTON_Y)),
            ),
        ),
    )

    override fun writeFiles(ctx: TemplateContext) {
        val script = File(ctx.assetsDir, "Scripts/$SCRIPT_FILE").also { it.parentFile.mkdirs() }
        val input = RacingTemplate::class.java.getResourceAsStream(SCRIPT_RESOURCE) ?: error("Missing resource $SCRIPT_RESOURCE")
        input.use { source -> script.outputStream().use { source.copyTo(it) } }
        File(ctx.assetsDir, ProjectLayout.STRINGS_FILE).appendText(strings.joinToString("\n", postfix = "\n"))
    }

    override fun buildScenes(ctx: TemplateContext, prefabs: PrefabsGenerator): List<Scene> =
        listOf(circuit(File(ctx.assetsDir, "Scripts/$SCRIPT_FILE").absolutePath))

    override fun configure(project: Project) {
        project.description = "Car racing time trial: three laps through the gates of a closed circuit"
    }

    private fun material(color: Vector4f, glow: Float = 0f) = Material(
        baseColor = Vector4f(color), roughnessFactor = 0.8f, emissiveFactor = Vector3f(color.x, color.y, color.z).mul(glow),
    )

    /** The unit-cube mesh spans -1..1, so [half] is its scale. No collider. */
    private fun visual(name: String, center: Vector3f, half: Vector3f, color: Vector4f, yaw: Float = 0f, glow: Float = 0f) = GameObject(name)
        .addComponent(Transform(Vector3f(center), Vector3f(half)).also { it.rotation.y = yaw })
        .addComponent(RenderComponent(`3dModel`(EngineDefaults.Models.CUBE), material(color, glow)))

    private fun surfaced(b: TrackBox) = material(b.color).also { it.surface = b.surface }

    // Bullet scales the unit box collider with the transform.
    private fun solid(b: TrackBox) = GameObject(b.name)
        .addComponent(Transform(Vector3f(b.center), Vector3f(b.half)).also { it.rotation.y = b.yaw })
        .addComponent(RenderComponent(`3dModel`(EngineDefaults.Models.CUBE), surfaced(b)))
        .addComponent(RigidBody3D(0f, BodyType.Static).also { it.friction = 1f })
        .addComponent(BoxCollider3D(Vector3f(1f)))

    private fun gate(gate: Gate, start: Boolean): GameObject {
        val root = GameObject(gate.name).addComponent(Transform(Vector3f(gate.x, 0f, gate.z)).also { it.rotation.y = gate.yaw })
        val post = Vector3f(0.25f, GATE_HEIGHT / 2f, 0.25f)
        val side = TRACK_HALF_WIDTH + 0.25f
        root.addChild(visual("${gate.name}_PostLeft", Vector3f(side, GATE_HEIGHT / 2f, 0f), post, WHITE))
        root.addChild(visual("${gate.name}_PostRight", Vector3f(-side, GATE_HEIGHT / 2f, 0f), post, WHITE))
        root.addChild(visual("${gate.name}_Banner", Vector3f(0f, GATE_HEIGHT - 0.4f, 0f), Vector3f(side, 0.4f, 0.1f),
            if (start) WHITE else YELLOW, glow = 0.6f))
        root.addChild(visual("${gate.name}_Line", Vector3f(0f, 0.01f, 0f), Vector3f(TRACK_HALF_WIDTH, 0.01f, if (start) 0.5f else 0.15f), WHITE))
        return root
    }

    private fun car(): GameObject {
        val half = CAR_HALF_EXTENTS
        val vehicle = VehicleComponent()
        // Wheels at the chassis's lower edge rather than below it, so the car sits low.
        vehicle.wheels.forEach { it.offset.y = -0.2f }
        val car = GameObject(CAR)
            .addComponent(Transform(START))
            .addComponent(RigidBody3D(CAR_MASS).also { it.friction = 0.5f; it.angularDamping = 0.1f })
            .addComponent(BoxCollider3D(Vector3f(half)))
            .addComponent(vehicle)
        car.addChild(visual(CAR_BODY, Vector3f(), Vector3f(half), CAR_PAINT))
        car.addChild(visual("Cabin", Vector3f(0f, half.y + 0.25f, -0.3f), Vector3f(half.x * 0.8f, 0.25f, half.z * 0.45f), Vector4f(0.15f, 0.2f, 0.3f, 1f)))
        vehicle.wheels.forEachIndexed { i, w -> car.addChild(wheel(i, w)) }
        return car
    }

    /** In the editor it sits part way down the suspension; in Play the wheel component places it. */
    private fun wheel(index: Int, w: WheelConfig): GameObject {
        val rest = Vector3f(w.offset).add(0f, -w.suspensionMaxLength * 0.6f, 0f)
        return GameObject("Wheel_$index")
            .addComponent(Transform(rest, Vector3f(w.radius, w.width / 2f, w.radius)).also { it.rotation.set(WHEEL_REST_ROTATION) })
            .addComponent(RenderComponent(`3dModel`(EngineDefaults.Models.CYLINDER), material(TYRE)))
            .addComponent(VehicleWheelComponent(wheel = index, restRotation = Vector3f(WHEEL_REST_ROTATION)))
    }

    private fun text(name: String, key: String, args: List<String>, y: Float, size: Float, color: Vector4f = Vector4f(1f), anchorX: Float = 0.5f, x: Float = 0f) =
        GameObject(name)
            .addComponent(UIElementComponent().placed(anchorX, 0f, x, y, 1600f, size * 1.4f))
            .addComponent(UITextComponent(key, args, Vector4f(color), size, alignX = anchorX))

    private fun hud() = GameObject("Hud").addComponent(UICanvasComponent()).also {
        it.addChild(text("LapText", "racing.lap", listOf("0", "$LAPS"), 30f, 44f, YELLOW, anchorX = 0f, x = 40f))
        it.addChild(text("TimeText", "racing.time", listOf("0:00.0"), 90f, 36f, anchorX = 0f, x = 40f))
        it.addChild(text("LastLapText", "racing.last", listOf("-"), 140f, 30f, anchorX = 0f, x = 40f))
        it.addChild(text("BestText", "racing.best", listOf("-"), 185f, 30f, anchorX = 0f, x = 40f))
        it.addChild(text("SpeedText", "racing.speed", listOf("0"), 30f, 44f, YELLOW, anchorX = 1f, x = -40f))
        it.addChild(text("HintText", "racing.ready", emptyList(), 250f, 36f, Vector4f(0.85f, 0.95f, 1f, 1f)))
    }

    fun circuit(scriptPath: String? = null): Scene {
        val scene = Scene(SCENE_NAME)
        scene.addComponent(EnvironmentComponent(skyTexture = Texture(filePath = EngineDefaults.Textures.SKY_HDRI), renderFog = false))
            .addComponent(ScenePhysicsComponent())
        scene.children.add(SceneSun.create())
        TRACK.forEach { scene.children.add(solid(it)) }
        SURFACE_STRIP.forEach { scene.children.add(solid(it)) }
        GATES.forEachIndexed { i, g -> scene.children.add(gate(g, start = i == 0)) }
        scene.children.add(car())
        scene.children.add(
            GameObject(CAMERA).addComponent(CameraComponent(isDefault = true))
                .addComponent(Transform(Vector3f(START).add(0f, 3f, -8f)))
                .addComponent(FollowCameraComponent(targetName = CAR, distance = 8f, pivotHeight = 1.2f, pitch = 12f).also {
                    it.usePlayerPresets = false
                    it.autoAlignDelay = 0f
                    it.autoAlignSharpness = 4f
                })
        )
        scene.children.add(hud())
        if (scriptPath != null) scene.children.add(GameObject(CONTROLLER).addComponent(ScriptComponent(scriptPath)))
        return scene
    }
}
