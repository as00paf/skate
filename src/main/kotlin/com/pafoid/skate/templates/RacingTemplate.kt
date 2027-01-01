package com.pafoid.skate.templates

import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.project.Project
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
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
import com.pafoid.skate.engine.ecs.components.TyreEffectsComponent
import com.pafoid.skate.engine.ecs.components.VehicleDriveComponent
import com.pafoid.skate.engine.ecs.components.VehicleWheelComponent
import com.pafoid.skate.engine.ecs.components.WheelConfig
import com.pafoid.skate.engine.ecs.components.meshColliderFromModel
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
import com.pafoid.skate.engine.ui.UIImageComponent
import com.pafoid.skate.engine.ui.UITextComponent
import org.joml.Vector3f
import org.joml.Vector4f
import java.io.File
import kotlin.math.cos
import kotlin.math.sin

object RacingTemplate : ProjectTemplate {
    const val ID = "racing"
    const val SCENE_NAME = "Racing"
    const val CAR = "Car"
    const val CAR_BODY = "Body"
    const val CAMERA = "Camera"
    const val RACING_LINE = "RacingLine"
    const val CONTROLLER = "RaceController"
    const val GATE_PREFIX = "Gate_"
    private const val HINT_PANEL = "HintPanel"
    private const val NEXT_PANEL = "NextPanel"
    const val SCRIPT_FILE = "race.kts"
    const val SCRIPT_RESOURCE = "/templates/racing/race.kts"
    const val SCENARIOS = "racing"

    const val DRIVE_ACTION = "racing.drive"
    const val STEER_ACTION = "racing.steer"
    const val RESET_ACTION = "racing.reset"
    const val HANDBRAKE_ACTION = "racing.handbrake"

    const val LAPS = 3

    const val START_LINE = 90f
    const val GATE_HALF_WIDTH = 7.6f
    const val GATE_HEIGHT = 5f

    val CAR_HALF_EXTENTS: Vector3f get() = Vector3f(0.95f, 0.3f, 2.1f)
    const val CAR_MASS = 1500f
    const val START_BEHIND_LINE = 8f
    const val START_HEIGHT = 1.1f
    val START: Vector3f get() = RacingTrack.at(START_LINE - START_BEHIND_LINE).position.add(0f, START_HEIGHT, 0f)

    data class Gate(val name: String, val x: Float, val z: Float, val yaw: Float) {
        val direction: Pair<Float, Float> get() = Math.toRadians(yaw.toDouble()).let { sin(it).toFloat() to cos(it).toFloat() }
    }

    val GATES: List<Gate> = listOf(
        START_LINE,
        RacingTrack.middle("return"),
        RacingTrack.middle("esses"),
        RacingTrack.start("back straight") + 8f,
        RacingTrack.middle("bend"),
    ).mapIndexed { i, s ->
        val point = RacingTrack.at(s)
        Gate("$GATE_PREFIX$i", point.position.x, point.position.z, Math.toDegrees(point.yaw.toDouble()).toFloat())
    }

    private val GRASS = Vector4f(0.36f, 0.56f, 0.27f, 1f)
    private val YELLOW = Vector4f(1f, 0.85f, 0.1f, 1f)
    private val WHITE = Vector4f(0.95f, 0.95f, 0.95f, 1f)

    private val strings = mapOf(
        "racing.lap" to TemplateText("Lap  %s / %s", "Tour  %s / %s"),
        "racing.time" to TemplateText("Time  %s", "Temps  %s"),
        "racing.last" to TemplateText("Last lap  %s", "Dernier tour  %s"),
        "racing.best" to TemplateText("Best lap  %s", "Meilleur tour  %s"),
        "racing.speed" to TemplateText("%s km/h", "%s km/h"),
        "racing.ready" to TemplateText(
            "Drive through the start line to start the clock",
            "Franchissez la ligne de départ pour lancer le chrono",
        ),
        "racing.next" to TemplateText("Next: the yellow gate", "Prochaine porte : la jaune"),
        "racing.finished" to TemplateText(
            "Finished in %s!  Best lap %s.  {action:$RESET_ACTION} to race again",
            "Terminé en %s !  Meilleur tour %s.  {action:$RESET_ACTION} pour recommencer",
        ),
    )

    override val id = ID
    override val category = TemplateCategory.SAMPLE
    override val icon = Icons.CLOCK
    override val sceneNames = listOf(SCENE_NAME)
    override val pauseMenu = TemplatePauseMenu.CHASE_CAMERA

    override val instructions = TemplateInstructions(
        "Drive three laps through the yellow gates, fast",
        "Faites trois tours en passant les portes jaunes, vite",
        listOf(
            InstructionLine("drive", listOf(DRIVE_ACTION), "throttle, brake, reverse", "accélérer, freiner, reculer"),
            InstructionLine("steer", listOf(STEER_ACTION), "steer", "tourner"),
            InstructionLine("handbrake", listOf(HANDBRAKE_ACTION), "hand brake", "frein à main"),
            InstructionLine(
                "restart", listOf(RESET_ACTION),
                "restart; hold: back to the last gate", "recommencer ; maintenir : retour à la dernière porte",
            ),
        ),
        scale = 0.7f,
    )
    override val ownFiles: List<String>
        get() = listOf("Assets/Scripts/$SCRIPT_FILE", ProjectActionSet.DEFAULT_PATH) + RacingModels.PATHS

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
        TemplateScenarios.write(SCENARIOS, ctx.projectDir)
        val script = File(ctx.assetsDir, "Scripts/$SCRIPT_FILE").also { it.parentFile.mkdirs() }
        val input = RacingTemplate::class.java.getResourceAsStream(SCRIPT_RESOURCE) ?: error("Missing resource $SCRIPT_RESOURCE")
        input.use { source -> script.outputStream().use { source.copyTo(it) } }
        RacingModels.write(ctx.projectDir, ctx.assetsDir)
        TemplateStrings.write(ctx.assetsDir, strings)
    }

    override fun buildScenes(ctx: TemplateContext, prefabs: PrefabsGenerator): List<Scene> {
        val assets = ctx.assetsDir.absolutePath + File.separator
        return listOf(circuit(assets, scripted = true) { RacingModels.guid(assets, it) })
    }

    override fun configure(project: Project) {
        project.description = "Car racing time trial: three laps through the gates of a closed circuit"
    }

    private fun material(color: Vector4f, glow: Float = 0f) = Material(
        baseColor = Vector4f(color), roughnessFactor = 0.8f, emissiveFactor = Vector3f(color.x, color.y, color.z).mul(glow),
    )

    private fun visual(name: String, center: Vector3f, half: Vector3f, color: Vector4f, yaw: Float = 0f, glow: Float = 0f) = GameObject(name)
        .addComponent(Transform(Vector3f(center), Vector3f(half)).also { it.rotation.y = yaw })
        .addComponent(RenderComponent(`3dModel`(EngineDefaults.Models.CUBE), material(color, glow)))

    private fun roadPart(part: RacingRoad.Part, props: RacingProps, meshRef: (String) -> String): GameObject {
        val material = Material(roughnessFactor = 0.9f)
        part.surface?.let { material.surface = it.id }
        val piece = GameObject(part.name).addComponent(Transform()).addComponent(props.drawn(part.name, material))
        if (part.surface == null) return piece
        return piece.addComponent(RigidBody3D(0f, BodyType.Static).also { it.friction = 1f })
            .addComponent(meshColliderFromModel(meshRef(part.name)))
    }

    private fun ground(): List<GameObject> = listOf(-300f, -150f, 0f, 150f)
        .flatMap { x -> listOf(-140f, 45f, 230f, 415f).map { z -> x to z } }
        .mapIndexed { i, (x, z) ->
            val half = Vector3f(75f, 0.5f, 92.5f)
            val grass = material(GRASS).also { it.surface = SurfaceTypes.GRASS.id }
            GameObject("Ground_$i").addComponent(Transform(Vector3f(x, RacingScenery.GROUND_TOP - half.y, z), half))
                .addComponent(RenderComponent(`3dModel`(EngineDefaults.Models.CUBE), grass))
                .addComponent(RigidBody3D(0f, BodyType.Static).also { it.friction = 1f })
                .addComponent(BoxCollider3D(Vector3f(1f)))
        }

    private fun gate(gate: Gate, start: Boolean): GameObject {
        val root = GameObject(gate.name).addComponent(Transform(Vector3f(gate.x, 0f, gate.z)).also { it.rotation.y = gate.yaw })
        val post = Vector3f(0.25f, GATE_HEIGHT / 2f, 0.25f)
        val side = GATE_HALF_WIDTH
        root.addChild(visual("${gate.name}_PostLeft", Vector3f(side, GATE_HEIGHT / 2f, 0f), post, WHITE))
        root.addChild(visual("${gate.name}_PostRight", Vector3f(-side, GATE_HEIGHT / 2f, 0f), post, WHITE))
        root.addChild(visual("${gate.name}_Banner", Vector3f(0f, GATE_HEIGHT - 0.4f, 0f), Vector3f(side, 0.4f, 0.1f),
            if (start) WHITE else YELLOW, glow = 0.6f))
        if (!start) {
            val line = Vector3f(RacingTrack.HALF_WIDTH, 0.006f, 0.15f)
            root.addChild(visual("${gate.name}_Line", Vector3f(0f, 0.012f, 0f), line, WHITE))
        }
        return root
    }

    private fun car(props: RacingProps): GameObject {
        val vehicle = racingVehicle()
        val car = GameObject(CAR)
            .addComponent(Transform(START))
            .addComponent(racingChassis())
            .addComponent(BoxCollider3D(CAR_HALF_EXTENTS))
            .addComponent(vehicle)
            .addComponent(VehicleDriveComponent())
            .addComponent(TyreEffectsComponent())
        car.addChild(
            GameObject(CAR_BODY).addComponent(Transform(Vector3f(0f, -GROUND_BELOW_CAR, 0f), Vector3f(CAR_SCALE)))
                .addComponent(props.pack(RacingModels.CAR)),
        )
        vehicle.wheels.forEachIndexed { i, w -> car.addChild(wheel(i, w, props)) }
        return car
    }

    private fun wheel(index: Int, w: WheelConfig, props: RacingProps): GameObject =
        GameObject("Wheel_$index")
            .addComponent(Transform(Vector3f(w.offset.x, w.radius - GROUND_BELOW_CAR, w.offset.z), Vector3f(CAR_SCALE)))
            .addComponent(props.pack(if (w.offset.x > 0f) RacingModels.WHEEL_LEFT else RacingModels.WHEEL_RIGHT))
            .addComponent(VehicleWheelComponent(wheel = index))

    private fun text(name: String, key: String, args: List<String>, y: Float, size: Float, color: Vector4f = Vector4f(1f), anchorX: Float = 0.5f, x: Float = 0f) =
        GameObject(name)
            .addComponent(UIElementComponent().placed(anchorX, 0f, x, y, 1600f, size * 1.4f))
            .addComponent(UITextComponent(key, args, Vector4f(color), size, alignX = anchorX))

    private fun panel(name: String, element: UIElementComponent) = GameObject(name).addComponent(element)
        .addComponent(UIImageComponent(tint = Vector4f(0.03f, 0.06f, 0.14f, 0.66f)))

    private fun hud() = GameObject("Hud").addComponent(UICanvasComponent()).also {
        it.addChild(panel("LapPanel", UIElementComponent().placed(0f, 0f, 20f, 16f, 400f, 226f)))
        it.addChild(panel("SpeedPanel", UIElementComponent().placed(1f, 0f, -20f, 16f, 270f, 90f)))
        it.addChild(panel(HINT_PANEL, UIElementComponent().placed(0.5f, 0f, 0f, 238f, 1000f, 74f)))
        it.addChild(panel(NEXT_PANEL, UIElementComponent(visible = false).placed(0.5f, 0f, 0f, 238f, 560f, 74f)))
        it.addChild(text("LapText", "racing.lap", listOf("0", "$LAPS"), 30f, 44f, YELLOW, anchorX = 0f, x = 40f))
        it.addChild(text("TimeText", "racing.time", listOf("0:00.0"), 90f, 36f, anchorX = 0f, x = 40f))
        it.addChild(text("LastLapText", "racing.last", listOf("-"), 140f, 30f, anchorX = 0f, x = 40f))
        it.addChild(text("BestText", "racing.best", listOf("-"), 185f, 30f, anchorX = 0f, x = 40f))
        it.addChild(text("SpeedText", "racing.speed", listOf("0"), 30f, 44f, YELLOW, anchorX = 1f, x = -40f))
        it.addChild(text("HintText", "racing.ready", emptyList(), 250f, 36f, Vector4f(0.85f, 0.95f, 1f, 1f)))
    }

    fun circuit(
        assetsPrefix: String = "Assets/",
        scripted: Boolean = false,
        meshRef: (String) -> String = { it },
    ): Scene {
        val props = RacingProps(assetsPrefix)
        val scene = Scene(SCENE_NAME)
        scene.addComponent(EnvironmentComponent(skyTexture = Texture(filePath = EngineDefaults.Textures.SKY_HDRI), renderFog = false))
            .addComponent(ScenePhysicsComponent())
        scene.addChild(SceneSun.create())
        ground().forEach(scene::addChild)
        val road = GameObject("Circuit").addComponent(Transform())
        RacingRoad.parts().forEach { road.addChild(roadPart(it, props, meshRef)) }
        scene.addChild(road)
        RacingScenery(props).groups().forEach(scene::addChild)
        GATES.forEachIndexed { i, g -> scene.addChild(gate(g, start = i == 0)) }
        scene.addChild(racingLine(RACING_LINE, START_LINE))
        scene.addChild(car(props))
        scene.addChild(
            GameObject(CAMERA).addComponent(CameraComponent(isDefault = true))
                .addComponent(Transform(Vector3f(START).add(0f, 3f, -8f)))
                .addComponent(FollowCameraComponent(targetName = CAR, distance = 8f, pivotHeight = 1.2f, pitch = 12f).also {
                    it.usePlayerPresets = false
                    it.autoAlignDelay = 0f
                    it.autoAlignSharpness = 4f
                    it.autoAlignMaxAngle = 180f
                    it.maxTrail = 0.5f
                    it.speedFov = 13f
                    it.lookAhead = 0.6f
                })
        )
        scene.addChild(hud())
        if (scripted) {
            val script = ScriptComponent("${assetsPrefix}Scripts/$SCRIPT_FILE")
            scene.addChild(GameObject(CONTROLLER).addComponent(script))
        }
        return scene
    }
}
