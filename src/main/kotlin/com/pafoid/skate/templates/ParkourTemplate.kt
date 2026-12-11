package com.pafoid.skate.templates

import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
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
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import org.joml.Vector3f
import org.joml.Vector4f
import java.io.File

/**
 * The "Parkour" template (TLG-41, ANI-33 §7 i9; TLG-13's parkour demo): an on-foot runner with the engine's
 * traversal moves (GPL-55 vault, GPL-56 ledges, GPL-54 stairs foot IK) on a straight course along -Z. The course is
 * as wide as its floor, so each obstacle must be crossed:
 *
 * 1. two waist-high boxes to vault (run into them, or jump near them);
 * 2. a flight of stairs up and down (foot IK on the treads);
 * 3. a 2 m wall to grab and climb onto, then drop off its back;
 * 4. a 2 m wall under a low roof: grab it, shimmy right (D) to the open end, climb up there;
 * 5. the goal pad.
 *
 * The runner and camera use engine components only (`PlayerController`, `LocomotionComponent`, `TraversalComponent`,
 * `FollowCameraComponent`); the script `Assets/Scripts/course.kts` on `CourseController` only times the run, shows
 * the HUD and puts the runner back at the start (R, or a fall off the course).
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

    /** Half the course's width (m): every obstacle spans it. */
    const val HALF_WIDTH = 6f
    const val RUNNER_MASS = 80f
    const val RUNNER_HEIGHT = 1.82f
    const val RUNNER_RADIUS = 0.25f

    // Course stations along -Z (near faces)
    const val VAULT_1_Z = -8f
    const val VAULT_2_Z = -16f
    const val VAULT_HEIGHT = 1f
    const val VAULT_DEPTH = 0.4f
    const val STAIRS_Z = -22f
    const val STAIRS_STEPS = 5
    const val STAIRS_RISER = 0.15f
    const val STAIRS_TREAD = 0.3f
    const val STAIRS_LANDING = 1.5f
    const val CLIMB_WALL_Z = -32f
    const val CLIMB_WALL_DEPTH = 3f
    const val WALL_HEIGHT = 2f
    const val SHIMMY_WALL_Z = -42f
    const val SHIMMY_WALL_DEPTH = 2f
    /** The low roof over the shimmy wall's top leaves this much open at its +X end (the runner's right). */
    const val SHIMMY_OPEN_WIDTH = 1.5f
    /** Gap between the shimmy wall's top and the roof: too low to stand, enough for the hands. */
    const val ROOF_GAP = 1.2f
    const val GOAL_Z = -52f
    const val GOAL_HALF = 1.5f
    const val FLOOR_START_Z = 5f
    const val FLOOR_END_Z = -58f

    /** A static axis-aligned box of the course, [min] to [max] in world metres. */
    data class CourseBox(val name: String, val min: Vector3f, val max: Vector3f, val color: Vector4f) {
        val center: Vector3f get() = Vector3f(min).add(max).mul(0.5f)
        val half: Vector3f get() = Vector3f(max).sub(min).mul(0.5f)
    }

    private val FLOOR = Vector4f(0.5f, 0.52f, 0.56f, 1f)
    private val ORANGE = Vector4f(0.85f, 0.5f, 0.2f, 1f)
    private val STONE = Vector4f(0.6f, 0.58f, 0.52f, 1f)
    private val BLUE = Vector4f(0.35f, 0.55f, 0.75f, 1f)
    private val ROOF = Vector4f(0.3f, 0.3f, 0.36f, 1f)
    private val YELLOW = Vector4f(1f, 0.85f, 0.1f, 1f)

    private fun across(name: String, zNear: Float, depth: Float, bottom: Float, top: Float, color: Vector4f) =
        CourseBox(name, Vector3f(-HALF_WIDTH, bottom, zNear - depth), Vector3f(HALF_WIDTH, top, zNear), color)

    /** Every solid piece of the course. */
    val COURSE: List<CourseBox> = buildList {
        add(CourseBox("Floor", Vector3f(-HALF_WIDTH, -0.5f, FLOOR_END_Z), Vector3f(HALF_WIDTH, 0f, FLOOR_START_Z), FLOOR))
        add(across("Vault_1", VAULT_1_Z, VAULT_DEPTH, 0f, VAULT_HEIGHT, ORANGE))
        add(across("Vault_2", VAULT_2_Z, VAULT_DEPTH, 0f, VAULT_HEIGHT, ORANGE))
        // Stairs: up STAIRS_STEPS - 1 treads to a landing, then down the same treads
        var z = STAIRS_Z
        for (i in 1 until STAIRS_STEPS) {
            add(across("Stairs_Up_$i", z, STAIRS_TREAD, 0f, i * STAIRS_RISER, STONE)); z -= STAIRS_TREAD
        }
        add(across("Stairs_Landing", z, STAIRS_LANDING, 0f, STAIRS_STEPS * STAIRS_RISER, STONE)); z -= STAIRS_LANDING
        for (i in STAIRS_STEPS - 1 downTo 1) {
            add(across("Stairs_Down_$i", z, STAIRS_TREAD, 0f, i * STAIRS_RISER, STONE)); z -= STAIRS_TREAD
        }
        add(across("Climb_Wall", CLIMB_WALL_Z, CLIMB_WALL_DEPTH, 0f, WALL_HEIGHT, BLUE))
        add(across("Shimmy_Wall", SHIMMY_WALL_Z, SHIMMY_WALL_DEPTH, 0f, WALL_HEIGHT, BLUE))
        add(CourseBox("Shimmy_Roof",
            Vector3f(-HALF_WIDTH, WALL_HEIGHT + ROOF_GAP, SHIMMY_WALL_Z - SHIMMY_WALL_DEPTH),
            Vector3f(HALF_WIDTH - SHIMMY_OPEN_WIDTH, WALL_HEIGHT + ROOF_GAP + 0.2f, SHIMMY_WALL_Z), ROOF))
    }

    val START: Vector3f get() = Vector3f(0f, 0.05f, 0f)

    private val strings = listOf(
        "parkour.time=Time  %s",
        "parkour.best=Best  %s",
        "parkour.ready=Run to start the clock",
        "parkour.finished=Finished in %s!  R to run again",
        "parkour.controls=W A S D move,  Shift run,  Space jump / vault / grab / climb,  Ctrl drop,  A / D shimmy,  right mouse drag camera,  R restart",
        "parkour.hint.vault=Run into the boxes to vault them (or jump close to them)",
        "parkour.hint.stairs=Stairs: the feet stay on the treads",
        "parkour.hint.climb=Press Space at the wall (or jump at it) to grab the edge, then W or Space to climb up",
        "parkour.hint.shimmy=Low roof: grab the wall, shimmy right with D to the open end, then climb",
        "parkour.hint.goal=Reach the yellow pad",
    )

    override val id = ID
    override val category = TemplateCategory.SAMPLE
    override val icon = Icons.USER
    override val sceneNames = listOf(SCENE_NAME)
    override val ownFiles = listOf("Assets/Scripts/$SCRIPT_FILE")

    override fun writeFiles(ctx: TemplateContext) {
        val script = File(ctx.assetsDir, "Scripts/$SCRIPT_FILE").also { it.parentFile.mkdirs() }
        val input = ParkourTemplate::class.java.getResourceAsStream(SCRIPT_RESOURCE) ?: error("Missing resource $SCRIPT_RESOURCE")
        input.use { source -> script.outputStream().use { source.copyTo(it) } }
        File(ctx.assetsDir, ProjectLayout.STRINGS_FILE).appendText(strings.joinToString("\n", postfix = "\n"))
    }

    override fun buildScenes(ctx: TemplateContext, prefabs: PrefabsGenerator): List<Scene> =
        listOf(course(prefabs, File(ctx.assetsDir, "Scripts/$SCRIPT_FILE").absolutePath))

    override fun configure(project: Project) {
        project.description = "Parkour course: vault, stairs, ledge grab, shimmy and climb with the engine's traversal moves"
    }

    private fun box(b: CourseBox, glow: Float = 0f) = GameObject(b.name)
        .addComponent(Transform(b.center, b.half))
        .addComponent(RenderComponent(`3dModel`(EngineDefaults.Models.CUBE), Material(
            baseColor = Vector4f(b.color), roughnessFactor = 0.8f, emissiveFactor = Vector3f(b.color.x, b.color.y, b.color.z).mul(glow),
        )))

    // The cube model spans -1..1, scaled by the half extents; Bullet scales the unit box collider with the transform.
    private fun solid(b: CourseBox) = box(b).addComponent(RigidBody3D(0f, BodyType.Static).also { it.friction = 1f })
        .addComponent(BoxCollider3D(Vector3f(1f)))

    private fun text(name: String, key: String, y: Float, size: Float, color: Vector4f = Vector4f(1f), anchorX: Float = 0.5f, x: Float = 0f) =
        GameObject(name)
            .addComponent(UIElementComponent().placed(anchorX, 0f, x, y, 1600f, size * 1.4f))
            .addComponent(UITextComponent(key, emptyList(), Vector4f(color), size, alignX = anchorX))

    private fun hud() = GameObject("Hud").addComponent(UICanvasComponent()).also {
        it.addChild(text("TimeText", "parkour.time", 30f, 44f, YELLOW, anchorX = 0f, x = 40f).also { t -> t.getComponent<UITextComponent>()!!.args = listOf("0:00.0") })
        it.addChild(text("BestText", "parkour.best", 90f, 34f, anchorX = 0f, x = 40f).also { t -> t.getComponent<UITextComponent>()!!.args = listOf("-") })
        it.addChild(text("HintText", "parkour.ready", 160f, 36f, Vector4f(0.85f, 0.95f, 1f, 1f)))
        it.addChild(text("Controls", "parkour.controls", 1020f, 26f, Vector4f(0.85f, 0.9f, 1f, 1f)))
    }

    fun course(prefabs: PrefabsGenerator, scriptPath: String? = null): Scene {
        val scene = Scene(SCENE_NAME)
        scene.addComponent(EnvironmentComponent(skyTexture = Texture(filePath = EngineDefaults.Textures.SKY_HDRI), renderFog = false))
            .addComponent(ScenePhysicsComponent())
        scene.children.add(SceneSun.create())
        COURSE.forEach { scene.children.add(solid(it)) }
        scene.children.add(box(CourseBox(GOAL, Vector3f(-GOAL_HALF, 0f, GOAL_Z - GOAL_HALF), Vector3f(GOAL_HALF, 0.04f, GOAL_Z + GOAL_HALF), YELLOW), glow = 1.2f))

        val clips = listOf(EngineDefaults.Animations.IDLE_0, EngineDefaults.Animations.RUNNING, EngineDefaults.Animations.JUMP, EngineDefaults.Animations.FALLING_IDLE)
        scene.children.add(prefabs.spawnAnimatedCharacter(RUNNER, START, EngineDefaults.Animations.WALKING, clips).apply {
            // Facing -Z, down the course
            getComponent<Transform>()?.rotation?.y = 180f
            // An upright capsule (PHY-19 §5.5): a box rigid body tipped over, caught on edges and stuck to walls by friction.
            addComponent(CharacterBody3D(radius = RUNNER_RADIUS, height = RUNNER_HEIGHT - 2f * RUNNER_RADIUS, mass = RUNNER_MASS))
            addComponent(InputStateComponent(source = InputSource.LOCAL))
            addComponent(PlayerController())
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
