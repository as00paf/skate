package com.pafoid.skate.templates

import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.project.Project
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.`3dModel`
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
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionKind
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.ProjectAction
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import org.joml.Vector3f
import org.joml.Vector4f
import java.io.File
import kotlin.math.cos
import kotlin.math.sin

/**
 * The "Racing" template (TLG-57, TLG-13b): a three-lap time trial for one car on a closed circuit, driven by the
 * engine's wheeled vehicle (`VehicleComponent`: `RaycastVehicleSolver` on Bullet and Simple, Jolt's own vehicle on
 * Jolt).
 *
 * The circuit is a rectangle with cut outer corners. Its centre line runs 2 × ([CENTER_HALF_X] + [CENTER_HALF_Z]) × 2 =
 * 280 m around a raised infield, between [TRACK_HALF_WIDTH] m-wide walls. Four gates, `Gate_0` (the start/finish
 * line) to `Gate_3`, must be driven through in order. Each gate is an empty object on the centre line, turned so
 * its local +Z is the driving direction; its posts, banner and line are children. Moving or turning a gate in the
 * editor moves the checkpoint.
 *
 * The script `Assets/Scripts/race.kts` on `RaceController`:
 * - maps the project actions [DRIVE_ACTION], [STEER_ACTION], [HANDBRAKE_ACTION] and [RESET_ACTION] to the car;
 * - checks the gates in order;
 * - times [LAPS] laps from the first crossing of the start line, and keeps the lap and best times;
 * - puts the car back on the last gate when it flips or falls;
 * - puts the car back at the start on R (gamepad Y).
 *
 * The wheels `Wheel_0`..`Wheel_3` are children of the car with a `VehicleWheelComponent` (PHY-61, TLG-58): in Play
 * they follow their wheel's suspension, steer angle and spin. The car's root is not scaled, so they are not skewed.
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
    private const val GAMEPAD_B = 1
    private const val GAMEPAD_Y = 3
    private const val GAMEPAD_LEFT_X = 0
    private const val GAMEPAD_LEFT_TRIGGER = 4
    private const val GAMEPAD_RIGHT_TRIGGER = 5

    const val LAPS = 3

    /** The centre line is the rectangle x in ±[CENTER_HALF_X], z in ±[CENTER_HALF_Z] (m). */
    const val CENTER_HALF_X = 20f
    const val CENTER_HALF_Z = 50f
    const val TRACK_HALF_WIDTH = 6f
    const val WALL_HEIGHT = 1f
    const val WALL_THICKNESS = 0.5f
    const val INFIELD_HEIGHT = 1f
    /** Half the side of the 45° block that cuts each outer corner. */
    const val CORNER_CUT_HALF = 3.5f
    const val GATE_HEIGHT = 5f

    /** Chassis: half extents (m) and mass (kg); the default `VehicleComponent` drivetrain is tuned for this car. */
    val CAR_HALF_EXTENTS: Vector3f get() = Vector3f(0.9f, 0.3f, 2f)
    const val CAR_MASS = 1500f
    /** The car starts on the start straight, [START_BEHIND_LINE] m before the line, facing +Z. */
    const val START_BEHIND_LINE = 8f
    const val START_HEIGHT = 1.2f
    /** Turns the engine cylinder (standing on Y) onto its side, its axle on the car's X axis. */
    val WHEEL_REST_ROTATION: Vector3f get() = Vector3f(0f, 0f, 90f)
    val START: Vector3f get() = Vector3f(CENTER_HALF_X, START_HEIGHT, -START_BEHIND_LINE)

    /** A gate: its centre on the centre line and its yaw in degrees (0 drives toward +Z, 90 toward +X). */
    data class Gate(val name: String, val x: Float, val z: Float, val yaw: Float) {
        /** The driving direction (x, z). */
        val direction: Pair<Float, Float> get() = Math.toRadians(yaw.toDouble()).let { sin(it).toFloat() to cos(it).toFloat() }
    }

    /** The gates in driving order (anticlockwise from above): up the +X straight, then the far end, the -X straight and the near end. */
    val GATES: List<Gate> = listOf(
        Gate("${GATE_PREFIX}0", CENTER_HALF_X, 0f, 0f),
        Gate("${GATE_PREFIX}1", 0f, CENTER_HALF_Z, -90f),
        Gate("${GATE_PREFIX}2", -CENTER_HALF_X, 0f, 180f),
        Gate("${GATE_PREFIX}3", 0f, -CENTER_HALF_Z, 90f),
    )

    /** A static box of the circuit, centred at [center], [half] extents, turned [yaw] degrees. */
    data class TrackBox(val name: String, val center: Vector3f, val half: Vector3f, val color: Vector4f, val yaw: Float = 0f)

    private val ASPHALT = Vector4f(0.22f, 0.23f, 0.25f, 1f)
    private val GRASS = Vector4f(0.3f, 0.55f, 0.25f, 1f)
    private val WALL = Vector4f(0.85f, 0.85f, 0.88f, 1f)
    private val RED = Vector4f(0.85f, 0.15f, 0.12f, 1f)
    private val YELLOW = Vector4f(1f, 0.85f, 0.1f, 1f)
    private val WHITE = Vector4f(0.95f, 0.95f, 0.95f, 1f)
    private val CAR_PAINT = Vector4f(0.9f, 0.2f, 0.15f, 1f)
    private val TYRE = Vector4f(0.08f, 0.08f, 0.08f, 1f)

    /** The outer walls' inner faces. */
    private val OUTER_X get() = CENTER_HALF_X + TRACK_HALF_WIDTH
    private val OUTER_Z get() = CENTER_HALF_Z + TRACK_HALF_WIDTH

    /** Every solid piece of the circuit. */
    val TRACK: List<TrackBox> = buildList {
        val margin = 20f
        add(TrackBox("Ground", Vector3f(0f, -0.5f, 0f), Vector3f(OUTER_X + margin, 0.5f, OUTER_Z + margin), ASPHALT))
        add(TrackBox("Infield",
            Vector3f(0f, INFIELD_HEIGHT / 2f, 0f),
            Vector3f(CENTER_HALF_X - TRACK_HALF_WIDTH, INFIELD_HEIGHT / 2f, CENTER_HALF_Z - TRACK_HALF_WIDTH), GRASS))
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

    private val strings = listOf(
        "racing.lap=Lap  %s / %s",
        "racing.time=Time  %s",
        "racing.last=Last lap  %s",
        "racing.best=Best lap  %s",
        "racing.speed=%s km/h",
        "racing.ready=Drive through the start line to start the clock",
        "racing.next=Next: the yellow gate",
        "racing.finished=Finished in %s!  Best lap %s.  R to race again",
        "racing.controls=W / S or triggers: throttle, brake and reverse,  A / D or stick: steer,  Space or B: hand brake,  R or Y: restart",
    )

    override val id = ID
    override val category = TemplateCategory.SAMPLE
    override val icon = Icons.CLOCK
    override val sceneNames = listOf(SCENE_NAME)
    override val pauseMenu = TemplatePauseMenu.ARCADE
    override val ownFiles = listOf("Assets/Scripts/$SCRIPT_FILE", ProjectActionSet.DEFAULT_PATH)

    /** The racing project's input actions: drive and steer axes (keys, arrows, triggers, left stick) and reset. */
    fun inputActions(): ProjectActionSet = ProjectActionSet(
        actions = listOf(
            ProjectAction(
                id = DRIVE_ACTION, name = "Drive", category = "Racing", kind = ActionKind.AXIS,
                defaults = listOf(
                    ActionBinding.Key(Keys.W), ActionBinding.Key(Keys.S, -1f),
                    ActionBinding.Key(Keys.UP), ActionBinding.Key(Keys.DOWN, -1f),
                    ActionBinding.GamepadAxis(GAMEPAD_RIGHT_TRIGGER), ActionBinding.GamepadAxis(GAMEPAD_LEFT_TRIGGER, -1f),
                ),
            ),
            ProjectAction(
                id = STEER_ACTION, name = "Steer", category = "Racing", kind = ActionKind.AXIS,
                defaults = listOf(
                    ActionBinding.Key(Keys.D), ActionBinding.Key(Keys.A, -1f),
                    ActionBinding.Key(Keys.RIGHT), ActionBinding.Key(Keys.LEFT, -1f),
                    ActionBinding.GamepadAxis(GAMEPAD_LEFT_X),
                ),
            ),
            ProjectAction(
                id = HANDBRAKE_ACTION, name = "Hand brake", category = "Racing",
                defaults = listOf(ActionBinding.Key(Keys.SPACE), ActionBinding.GamepadButton(GAMEPAD_B)),
            ),
            ProjectAction(
                id = RESET_ACTION, name = "Restart", category = "Racing",
                defaults = listOf(ActionBinding.Key(Keys.R), ActionBinding.GamepadButton(GAMEPAD_Y)),
            ),
        ),
    )

    override fun writeFiles(ctx: TemplateContext) {
        val script = File(ctx.assetsDir, "Scripts/$SCRIPT_FILE").also { it.parentFile.mkdirs() }
        val input = RacingTemplate::class.java.getResourceAsStream(SCRIPT_RESOURCE) ?: error("Missing resource $SCRIPT_RESOURCE")
        input.use { source -> script.outputStream().use { source.copyTo(it) } }
        File(ctx.projectDir, ProjectActionSet.DEFAULT_PATH).apply { parentFile.mkdirs() }.writeText(inputActions().toJson())
        File(ctx.assetsDir, ProjectLayout.STRINGS_FILE).appendText(strings.joinToString("\n", postfix = "\n"))
    }

    override fun buildScenes(ctx: TemplateContext, prefabs: PrefabsGenerator): List<Scene> =
        listOf(circuit(File(ctx.assetsDir, "Scripts/$SCRIPT_FILE").absolutePath))

    override fun configure(project: Project) {
        project.description = "Car racing time trial: three laps through the gates of a closed circuit"
        project.gameplaySettings.inputMappings.actionsPath = ProjectActionSet.DEFAULT_PATH
    }

    private fun material(color: Vector4f, glow: Float = 0f) = Material(
        baseColor = Vector4f(color), roughnessFactor = 0.8f, emissiveFactor = Vector3f(color.x, color.y, color.z).mul(glow),
    )

    /** A unit-cube mesh (it spans -1..1) scaled to [half], with no collider. */
    private fun visual(name: String, center: Vector3f, half: Vector3f, color: Vector4f, yaw: Float = 0f, glow: Float = 0f) = GameObject(name)
        .addComponent(Transform(Vector3f(center), Vector3f(half)).also { it.rotation.y = yaw })
        .addComponent(RenderComponent(`3dModel`(EngineDefaults.Models.CUBE), material(color, glow)))

    // Bullet scales the unit box collider with the transform.
    private fun solid(b: TrackBox) = visual(b.name, b.center, b.half, b.color, b.yaw)
        .addComponent(RigidBody3D(0f, BodyType.Static).also { it.friction = 1f })
        .addComponent(BoxCollider3D(Vector3f(1f)))

    /** A gate at [gate]: posts just outside both track edges, a banner over the track and a line on the ground. */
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

    /** The car: the physics body at the root (box collider, vehicle), its painted body and four wheel blocks as children. */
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

    /**
     * Wheel [index]'s visual: a cylinder turned onto its side by the wheel component's rest rotation. In the editor
     * it sits part way down the suspension; in Play the wheel component places it.
     */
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
        it.addChild(text("Controls", "racing.controls", emptyList(), 1020f, 26f, Vector4f(0.85f, 0.9f, 1f, 1f)))
    }

    fun circuit(scriptPath: String? = null): Scene {
        val scene = Scene(SCENE_NAME)
        scene.addComponent(EnvironmentComponent(skyTexture = Texture(filePath = EngineDefaults.Textures.SKY_HDRI), renderFog = false))
            .addComponent(ScenePhysicsComponent())
        scene.children.add(SceneSun.create())
        TRACK.forEach { scene.children.add(solid(it)) }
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

    /** The car object of [scene]. */
    fun carOf(scene: Scene): GameObject = scene.children.single { it.name == CAR }

    /** The car's vehicle in [scene]. */
    fun vehicleOf(scene: Scene): VehicleComponent = carOf(scene).getComponent<VehicleComponent>()!!
}
