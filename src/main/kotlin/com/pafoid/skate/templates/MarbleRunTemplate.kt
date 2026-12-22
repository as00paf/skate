package com.pafoid.skate.templates

import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CapsuleCollider3D
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionKind
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.ProjectAction
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.water.BuoyancyMode
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIImageComponent
import com.pafoid.skate.engine.ui.UITextComponent
import org.joml.Vector3f
import org.joml.Vector4f
import java.io.File
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** The three levels lie side by side in one scene, [LEVEL_SPACING] m apart along X, each running along -Z. */
object MarbleRunTemplate : ProjectTemplate {
    const val ID = "marble-run"
    const val SCENE_NAME = "MarbleRun"
    const val SCRIPT_FILE = "marble.kts"
    const val SCRIPT_RESOURCE = "/templates/marblerun/marble.kts"
    const val CONTROLLER = "GameController"
    const val MARBLE = "Marble"
    const val CAMERA = "Camera"
    const val LEVEL_SPACING = 100f
    const val MARBLE_SCALE = 0.5f
    const val LIVES = 3

    const val MOVE_X_ACTION = "marble.move_x"
    const val MOVE_Y_ACTION = "marble.move_y"
    const val JUMP_ACTION = "marble.jump"
    const val RESTART_ACTION = "marble.restart"

    val LEVEL_NAMES = listOf("Basics", "Hazards", "Heights")
    val HUD_TEXTS = listOf("LevelText", "LivesText", "GemsText", "TimeText")
    val OVERLAY_TEXTS = listOf("BannerText", "DetailText", "HintText")

    /** zFrom > zTo: the path runs along -Z. */
    data class Floor(val name: String, val x: Float, val top: Float, val zFrom: Float, val zTo: Float, val halfWidth: Float)

    data class Ramp(val name: String, val x: Float, val bottom: Float, val top: Float, val zFrom: Float, val zTo: Float, val halfWidth: Float)

    /** Not solid: spikes, crushers and pushers are hazards, goals and gems markers. */
    data class Marker(val name: String, val center: Vector3f, val half: Vector3f)

    class Level(
        val number: Int,
        val start: Vector3f,
        val floors: List<Floor>,
        val ramps: List<Ramp> = emptyList(),
        val goal: Vector3f,
        val gems: List<Vector3f>,
        val spikes: List<Marker> = emptyList(),
        val crushers: List<Marker> = emptyList(),
        val pushers: List<Marker> = emptyList(),
    )

    private fun ox(level: Int) = (level - 1) * LEVEL_SPACING

    /** World metres. Floors' tops are at y = 0 unless they climb. */
    val LEVELS: List<Level> = listOf(
        ox(1).let { x ->
            Level(
                1, Vector3f(x, 0.6f, 0f),
                floors = listOf(
                    Floor("Floor_1_1", x, 0f, 4f, -18f, 3f),
                    Floor("Floor_1_2", x, 0f, -20f, -36f, 3f),
                    Floor("Floor_1_3", x, 0f, -38.5f, -46f, 3f),
                    Floor("Floor_1_4", x, 2f, -54f, -64f, 3f),
                ),
                ramps = listOf(Ramp("Ramp_1_1", x, 0f, 2f, -46f, -54f, 3f)),
                goal = Vector3f(x, 2f, -60f),
                gems = listOf(Vector3f(x, 0.6f, -10f), Vector3f(x, 0.6f, -28f), Vector3f(x, 0.6f, -42f)),
            )
        },
        ox(2).let { x ->
            Level(
                2, Vector3f(x, 0.6f, 0f),
                floors = listOf(
                    Floor("Floor_2_1", x, 0f, 4f, -8f, 3f),
                    Floor("Bridge_2_1", x, 0f, -8f, -40f, 1.25f),
                    Floor("Floor_2_2", x, 0f, -42.5f, -54f, 3f),
                ),
                goal = Vector3f(x, 0f, -50f),
                gems = listOf(Vector3f(x + 0.65f, 0.6f, -12f), Vector3f(x - 0.65f, 0.6f, -20f), Vector3f(x, 0.6f, -47f)),
                spikes = listOf(
                    Marker("Spikes_2_1", Vector3f(x - 0.6f, 0.05f, -16f), Vector3f(0.65f, 0.05f, 0.6f)),
                    Marker("Spikes_2_2", Vector3f(x + 0.6f, 0.05f, -24f), Vector3f(0.65f, 0.05f, 0.6f)),
                ),
                crushers = listOf(Marker("Crusher_2_1", Vector3f(x, 1.7f, -32f), Vector3f(1.5f, 0.4f, 0.4f))),
            )
        },
        ox(3).let { x ->
            Level(
                3, Vector3f(x, 0.6f, 0f),
                floors = listOf(
                    Floor("Floor_3_1", x, 0f, 4f, -8f, 3f),
                    Floor("Stone_3_1", x, 0.4f, -10f, -16f, 1.5f),
                    Floor("Stone_3_2", x, 0.8f, -18f, -24f, 1.5f),
                    Floor("Stone_3_3", x, 1.2f, -26f, -32f, 1.5f),
                    Floor("Floor_3_2", x, 1.2f, -34f, -50f, 3f),
                    Floor("Floor_3_3", x, 3.2f, -58f, -66f, 3f),
                ),
                ramps = listOf(Ramp("Ramp_3_1", x, 1.2f, 3.2f, -50f, -58f, 3f)),
                goal = Vector3f(x, 3.2f, -62f),
                gems = listOf(Vector3f(x, 1.0f, -13f), Vector3f(x, 1.8f, -29f), Vector3f(x - 1.8f, 1.8f, -38f)),
                pushers = listOf(Marker("Pusher_3_1", Vector3f(x, 1.8f, -42f), Vector3f(0.8f, 0.6f, 0.8f))),
            )
        },
    )

    private val SFX = linkedMapOf(
        "SfxJump" to Tone(440.0, 880.0, 0.12, 0.35f),
        "SfxGem" to Tone(1320.0, 1760.0, 0.15, 0.4f),
        "SfxLose" to Tone(330.0, 110.0, 0.5, 0.6f),
        "SfxGoal" to Tone(660.0, 1320.0, 0.5, 0.6f),
        "SfxWin" to Tone(523.0, 1568.0, 1.0, 0.7f),
        "SfxOver" to Tone(220.0, 70.0, 1.0, 0.7f),
    )
    val SOUND_NAMES: List<String> get() = SFX.keys.toList()

    private val strings = listOf(
        "marble.level=Level %s: %s",
        "marble.lives=Lives  %s",
        "marble.gems=Gems  %s / %s",
        "marble.time=Time  %s",
        "marble.complete=Level %s complete!",
        "marble.over=GAME OVER",
        "marble.win=YOU WIN!",
        "marble.detail=Time %s   Gems %s / %s",
        "marble.hint=Press {action:$RESTART_ACTION} to play again",
    )

    private val YELLOW = Vector4f(1f, 0.85f, 0.1f, 1f)
    private val CYAN = Vector4f(0.1f, 0.9f, 1f, 1f)

    override val id = ID
    override val category = TemplateCategory.SAMPLE
    override val icon = Icons.ATOM
    override val sceneNames = listOf(SCENE_NAME)
    override val pauseMenu = TemplatePauseMenu.ARCADE

    override val instructions = TemplateInstructions(
        "Roll to the yellow goal: collect gems, avoid the red traps",
        "Roulez jusqu'au but jaune : gemmes oui, pièges rouges non",
        listOf(
            InstructionLine("forward", listOf(MOVE_Y_ACTION), "roll forward / back", "rouler en avant / en arrière"),
            InstructionLine("sideways", listOf(MOVE_X_ACTION), "roll left / right", "rouler à gauche / à droite"),
            InstructionLine("jump", listOf(JUMP_ACTION), "jump", "sauter"),
            InstructionLine("restart", listOf(RESTART_ACTION), "restart from level 1", "recommencer au niveau 1"),
        ),
    )
    override val ownFiles
        get() = listOf("Assets/Scripts/$SCRIPT_FILE", ProjectActionSet.DEFAULT_PATH) +
            SFX.keys.map { "Assets/Sounds/$it.wav" } + MarbleRunScenery.files

    /** Y is away from the camera; the stick's Y axis points down, hence its negative scale. */
    override val inputActions = ProjectActionSet(
        actions = listOf(
            ProjectAction(
                id = MOVE_X_ACTION, name = "Roll sideways", category = "Marble Run", kind = ActionKind.AXIS,
                defaults = listOf(
                    ActionBinding.Key(Keys.D), ActionBinding.Key(Keys.A, -1f),
                    ActionBinding.Key(Keys.RIGHT), ActionBinding.Key(Keys.LEFT, -1f),
                    ActionBinding.GamepadAxis(GamepadConstants.AXIS_LEFT_X),
                    ActionBinding.GamepadButton(GamepadConstants.BUTTON_DPAD_RIGHT),
                    ActionBinding.GamepadButton(GamepadConstants.BUTTON_DPAD_LEFT, -1f),
                ),
            ),
            ProjectAction(
                id = MOVE_Y_ACTION, name = "Roll forward", category = "Marble Run", kind = ActionKind.AXIS,
                defaults = listOf(
                    ActionBinding.Key(Keys.W), ActionBinding.Key(Keys.S, -1f),
                    ActionBinding.Key(Keys.UP), ActionBinding.Key(Keys.DOWN, -1f),
                    ActionBinding.GamepadAxis(GamepadConstants.AXIS_LEFT_Y, -1f),
                    ActionBinding.GamepadButton(GamepadConstants.BUTTON_DPAD_UP),
                    ActionBinding.GamepadButton(GamepadConstants.BUTTON_DPAD_DOWN, -1f),
                ),
            ),
            buttonAction(JUMP_ACTION, "Jump", "Marble Run", listOf(Keys.SPACE), listOf(GamepadConstants.BUTTON_A)),
            buttonAction(RESTART_ACTION, "Restart", "Marble Run", listOf(Keys.R), listOf(GamepadConstants.BUTTON_Y)),
        ),
    )

    override fun writeFiles(ctx: TemplateContext) {
        val script = File(ctx.assetsDir, "Scripts/$SCRIPT_FILE").also { it.parentFile.mkdirs() }
        val input = MarbleRunTemplate::class.java.getResourceAsStream(SCRIPT_RESOURCE) ?: error("Missing resource $SCRIPT_RESOURCE")
        input.use { source -> script.outputStream().use { source.copyTo(it) } }
        File(ctx.assetsDir, ProjectLayout.STRINGS_FILE).appendText(strings.joinToString("\n", postfix = "\n"))
        SFX.forEach { (name, tone) -> writeTone(File(ctx.assetsDir, "Sounds/$name.wav"), tone) }
        MarbleRunScenery.write(ctx.assetsDir)
    }

    override fun buildScenes(ctx: TemplateContext, prefabs: PrefabsGenerator): List<Scene> =
        listOf(game(File(ctx.assetsDir, "Scripts/$SCRIPT_FILE").absolutePath, ctx.assetsDir.absolutePath + File.separator))

    override fun configure(project: Project) {
        project.description = "Marble platformer: three levels with gems, hazards, lives and a goal, driven by a Kotlin script"
    }

    /** The script keeps the camera at this offset from the marble. */
    val CAMERA_OFFSET = Vector3f(0f, 4f, 9f)

    const val SLAB_THICKNESS = 0.5f
    val GOAL_HALF: Vector3f get() = Vector3f(1.2f, 0.03f, 1.2f)

    fun halfExtents(f: Floor) = Vector3f(f.halfWidth, SLAB_THICKNESS / 2f, (f.zFrom - f.zTo) / 2f)

    fun halfExtents(r: Ramp): Vector3f {
        val run = r.zFrom - r.zTo
        val rise = r.top - r.bottom
        return Vector3f(r.halfWidth, SLAB_THICKNESS / 2f, sqrt(run * run + rise * rise) / 2f + 0.1f)
    }

    private fun piece(name: String, transform: Transform, render: RenderComponent) =
        GameObject(name).addComponent(transform).addComponent(render)

    // The slab models span -1..1, scaled by the half extents; Bullet scales the unit box collider with the transform.
    private fun solid(go: GameObject) = go.addComponent(RigidBody3D(0f, BodyType.Static).also { it.friction = 0.9f })
        .addComponent(BoxCollider3D(Vector3f(1f)))

    private fun floor(f: Floor, scenery: MarbleRunScenery): GameObject {
        val center = Vector3f(f.x, f.top - SLAB_THICKNESS / 2f, (f.zFrom + f.zTo) / 2f)
        return solid(piece(f.name, Transform(center, halfExtents(f)), scenery.slab(f.name)))
    }

    /** A positive X rotation raises the -Z end. */
    private fun ramp(r: Ramp, scenery: MarbleRunScenery): GameObject {
        val angle = atan2(r.top - r.bottom, r.zFrom - r.zTo)
        val normal = Vector3f(0f, cos(angle), sin(angle))
        val topMiddle = Vector3f(r.x, (r.bottom + r.top) / 2f, (r.zFrom + r.zTo) / 2f)
        val center = topMiddle.sub(normal.mul(SLAB_THICKNESS / 2f))
        val rotation = Vector3f(Math.toDegrees(angle.toDouble()).toFloat(), 0f, 0f)
        return solid(piece(r.name, Transform(center, halfExtents(r), rotation), scenery.slab(r.name)))
    }

    private fun levelObjects(level: Level, scenery: MarbleRunScenery): List<GameObject> = buildList {
        val n = level.number
        add(GameObject("Start_$n").addComponent(Transform(Vector3f(level.start))))
        level.floors.forEach { add(floor(it, scenery)) }
        level.ramps.forEach { add(ramp(it, scenery)) }
        add(piece("Goal_$n", Transform(Vector3f(level.goal).add(0f, 0.03f, 0f), GOAL_HALF), scenery.goalPad()))
        addAll(scenery.goal(level))
        level.gems.forEachIndexed { k, p ->
            add(piece("Gem_${n}_${k + 1}", Transform(Vector3f(p), Vector3f(0.22f)), scenery.gem()))
        }
        fun hazards(markers: List<Marker>, model: String) =
            markers.forEach {
                add(piece(it.name, Transform(Vector3f(it.center), Vector3f(it.half)), scenery.hazard(model)))
            }
        hazards(level.spikes, "spikes")
        hazards(level.crushers, "crusher")
        hazards(level.pushers, "pusher")
        add(scenery.around(level))
    }

    private fun text(
        name: String, key: String, y: Float, size: Float, args: List<String> = emptyList(),
        x: Float = 0f, anchorX: Float = 0.5f, color: Vector4f = Vector4f(1f), visible: Boolean = true,
    ) = GameObject(name)
        .addComponent(UIElementComponent(visible = visible).placed(anchorX, 0f, x, y, 900f, size * 1.4f))
        .addComponent(UITextComponent(key, args, Vector4f(color), size, alignX = anchorX))

    private fun panel(name: String, element: UIElementComponent) =
        GameObject(name).addComponent(element)
            .addComponent(UIImageComponent(tint = Vector4f(0.03f, 0.06f, 0.14f, 0.66f)))

    private fun hud() = GameObject("Hud").addComponent(UICanvasComponent()).also {
        it.addChild(panel("HudPanel", UIElementComponent().placed(0f, 0f, 20f, 16f, 380f, 240f)))
        it.addChild(panel("HudBanner", UIElementComponent(visible = false).placed(0.5f, 0f, 0f, 370f, 1100f, 130f)))
        it.addChild(panel("HudDetail", UIElementComponent(visible = false).placed(0.5f, 0f, 0f, 370f, 1100f, 280f)))
        it.addChild(text("LevelText", "marble.level", 30f, 44f, listOf("1", LEVEL_NAMES[0]), x = 40f, anchorX = 0f, color = YELLOW))
        it.addChild(text("LivesText", "marble.lives", 90f, 36f, listOf("$LIVES"), x = 40f, anchorX = 0f))
        it.addChild(text("GemsText", "marble.gems", 140f, 36f, listOf("0", "${LEVELS.sumOf { l -> l.gems.size }}"), x = 40f, anchorX = 0f, color = CYAN))
        it.addChild(text("TimeText", "marble.time", 190f, 36f, listOf("0:00.0"), x = 40f, anchorX = 0f))
        it.addChild(text("BannerText", "marble.complete", 380f, 96f, listOf("1"), color = YELLOW, visible = false))
        it.addChild(text("DetailText", "marble.detail", 500f, 48f, listOf("0:00.0", "0", "0"), visible = false))
        it.addChild(text("HintText", "marble.hint", 580f, 40f, visible = false))
    }

    fun game(scriptPath: String, assetsPrefix: String): Scene {
        val scene = Scene(SCENE_NAME)
        val scenery = MarbleRunScenery(assetsPrefix)
        scene.addComponent(MarbleRunEffects.environment()).addComponent(ScenePhysicsComponent())
        scene.children.add(MarbleRunEffects.sun())
        scene.children.add(MarbleRunEffects.sea())

        val first = LEVELS.first().start
        val view = Vector3f(CAMERA_OFFSET).negate().normalize()
        scene.children.add(
            GameObject(CAMERA).addComponent(CameraComponent(isDefault = true))
                .addComponent(Transform(Vector3f(first).add(CAMERA_OFFSET), rotation = Vector3f(
                    Math.toDegrees(asin(-view.y).toDouble()).toFloat(), Math.toDegrees(atan2(view.x, -view.z).toDouble()).toFloat(), 0f,
                )))
        )

        LEVELS.forEach { scene.children.addAll(levelObjects(it, scenery)) }
        scene.children.addAll(MarbleRunEffects.bursts())

        scene.children.add(
            GameObject(MARBLE)
                .addComponent(Transform(Vector3f(first), Vector3f(MARBLE_SCALE)))
                .addComponent(RenderComponent(`3dModel`(EngineDefaults.Models.SPHERE), scenery.marble()))
                .addComponent(RigidBody3D(1f, useCCD = true).also { it.friction = 0.9f; it.angularDamping = 0.1f; it.buoyancy = BuoyancyMode.OFF })
                // Capsules take the uniform transform scale: sphere.obj has radius 0.7.
                .addComponent(CapsuleCollider3D(0.7f, 0.01f))
        )
        SFX.forEach { (name, tone) ->
            scene.children.add(GameObject(name).addComponent(Transform())
                .addComponent(AudioComponent(assetsPrefix + "Sounds/$name.wav", is3D = false, volume = tone.volume, playOnAwake = false)))
        }
        scene.children.add(hud())
        scene.children.add(GameObject(CONTROLLER).addComponent(ScriptComponent(scriptPath)))
        return scene
    }
}
