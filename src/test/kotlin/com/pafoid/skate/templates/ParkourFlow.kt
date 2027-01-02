package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.components.ClimbableComponent
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ScriptedActions
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.requireComponent
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import java.io.File

private typealias Places = Map<HumanoidBone, Vector3f>
private typealias Spins = Map<HumanoidBone, Quaternionf>

class FlowFrame(val index: Int, scene: Scene) {
    private val runner = requireNotNull(scene.findFirstByName(ParkourTemplate.RUNNER))
    private val lens = requireNotNull(scene.findFirstByName(ParkourTemplate.CAMERA))
    private val camera = lens.requireComponent<Transform>()
    private val pose = runner.requireComponent<SkeletonComponent>().pose
    private val world = Matrix4f(runner.requireComponent<Transform>().worldMatrix)
    private val animator = runner.requireComponent<Animator>()
    private val joints = pose.skeleton.getAllBones()
        .mapNotNull { b -> HumanoidBone.fromName(b.name)?.let { it to b.index } }.toMap()

    val move: TraversalState = runner.requireComponent<TraversalComponent>().state
    val shown = runner.getComponent<CharacterAnimationComponent>()?.state.orEmpty()
    val clip = animator.currentAnimation?.name.orEmpty()
    val clipTime = animator.currentTime
    val fade = animator.blendTime
    val grounded = runner.requireComponent<GroundStateComponent>().ground.grounded
    val facing = MotionMath.yawOfRotation(world.getNormalizedRotation(Quaternionf()))
    val feet: Vector3f = world.getTranslation(Vector3f())
    val eye = Vector3f(camera.translation)
    val view = Vector3f(camera.rotation)
    val fov = lens.requireComponent<CameraComponent>().verticalFovDegrees
    val bones = joints.mapValues { (_, i) ->
        world.transformPosition(pose.globalTransforms[i].getTranslation(Vector3f()))
    }

    private val posed = animator.ik.basePose ?: pose.localTransforms
    private val parents = IkPass.parentsOf(pose.skeleton)
    private fun onScreen(bone: Int) = Matrix4f(world).mul(IkSolvers.globalOf(parents, posed, bone))
    val clipBones = joints.mapValues { (_, i) ->
        world.transformPosition(IkSolvers.globalOf(parents, posed, i).getTranslation(Vector3f()))
    }
    val clipTurns = joints.mapValues { (bone, i) ->
        val own = if (bone == HumanoidBone.HIPS) onScreen(i) else posed[i]
        own.getUnnormalizedRotation(Quaternionf()).normalize()
    }
    val turns = joints.mapValues { (_, i) -> Matrix4f(pose.localTransforms[i]).getNormalizedRotation(Quaternionf()) }
}

class FlowPilot(
    private val actions: ScriptedActions,
    private val past: List<FlowFrame>,
    private val log: MutableList<String>,
) {
    private val held = HashMap<String, Float>()
    private val done = HashSet<String>()
    private val tapped = HashMap<String, Int>()
    lateinit var now: FlowFrame
        private set

    val z: Float get() = now.feet.z

    fun next(frame: FlowFrame) {
        now = frame
        tapped.filterValues { frame.index >= it }.keys.toList().forEach {
            tapped.remove(it)
            hold(it, 0f)
        }
    }

    fun hold(action: String, value: Float) {
        if ((held[action] ?: 0f) == value) return
        held[action] = value
        actions.set(action, value)
        log += """{"frame": ${now.index}, "action": "$action", "value": $value}"""
    }

    fun run(on: Boolean = true) {
        hold(CharacterActions.MOVE_Y, if (on) 1f else 0f)
        hold(CharacterActions.SPRINT, if (on) 1f else 0f)
    }

    fun walk() = hold(CharacterActions.MOVE_Y, 1f)

    fun tapOnce(action: String, name: String = action, whenever: Boolean) {
        if (!whenever || !done.add(name)) return
        hold(action, 1f)
        tapped[action] = now.index + TAP_FRAMES
    }

    fun framesIn(move: TraversalState) = past.count { it.move == move }

    fun framesSince(z: Float): Int {
        val there = past.indexOfFirst { it.feet.z < z }
        return if (there < 0) 0 else past.size - there
    }

    private companion object {
        const val TAP_FRAMES = 3
    }
}

class FlowTilt(val degrees: Float, private val pivot: Vector3f) {
    fun moved(center: Vector3f): Vector3f =
        Vector3f(center).sub(pivot).rotateX(Math.toRadians(degrees.toDouble()).toFloat()).add(pivot)
}

class FlowRun(
    val name: String,
    val boxes: List<ParkourTemplate.CourseBox>,
    val frames: Int,
    val from: Vector3f = Vector3f(0f, 0.05f, 0f),
    val tilts: Map<String, FlowTilt> = emptyMap(),
    val drive: FlowPilot.() -> Unit,
)

class ParkourFlow(private val course: ParkourCourse) {
    private fun solid(b: ParkourTemplate.CourseBox, tilt: FlowTilt? = null) = GameObject(b.name)
        .addComponent(
            Transform(tilt?.moved(b.center) ?: b.center, b.half, Vector3f(tilt?.degrees ?: 0f, 0f, 0f)),
        )
        .addComponent(
            RenderComponent(
                `3dModel`(EngineDefaults.Models.CUBE),
                Material(baseColor = b.color, roughnessFactor = 0.8f),
            ),
        )
        .addComponent(RigidBody3D(0f, BodyType.Static).also { it.friction = 1f })
        .addComponent(BoxCollider3D(Vector3f(1f)))
        .also { go -> b.climb?.let { go.addComponent(ClimbableComponent(it)) } }

    private fun clear(scene: Scene, run: FlowRun) {
        val keep = setOf(ParkourTemplate.RUNNER, ParkourTemplate.CAMERA, "Sun")
        scene.children.filter { it.name !in keep }.toList().forEach(scene::removeChild)
        val floor = ParkourTemplate.COURSE.first { it.name == "Floor" }
        val ground = floor.copy(min = Vector3f(-12f, -0.5f, -90f), max = Vector3f(12f, 0f, 20f))
        (run.boxes + ground).forEach { scene.addChild(solid(it, run.tilts[it.name])) }
    }

    fun record(run: FlowRun, out: File? = null): List<FlowFrame> {
        val seen = ArrayList<FlowFrame>()
        val log = ArrayList<String>()
        var pilot: FlowPilot? = null
        course.prepare = { scene ->
            clear(scene, run)
            out?.resolve("${run.name}.scene")
                ?.writeText(course.serializer.encodeFile(FileKind.SCENE, scene))
        }
        course.play(run.from, run.frames, emptyList()) { _, actions ->
            val scene = requireNotNull(course.engine.sceneManager.currentScene)
            val frame = FlowFrame(seen.size + 2, scene)
            seen += frame
            val at = pilot ?: FlowPilot(actions, seen, log).also { pilot = it }
            at.next(frame)
            run.drive(at)
        }
        out?.resolve("${run.name}.input.jsonl")?.writeText(log.joinToString("\n"))
        out?.resolve("${run.name}.csv")?.writeText(csv(seen, FlowFrame::bones, FlowFrame::turns))
        out?.resolve("${run.name}.clips.csv")?.writeText(csv(seen, FlowFrame::clipBones, FlowFrame::clipTurns))
        return seen
    }

    private fun csv(frames: List<FlowFrame>, places: (FlowFrame) -> Places, spins: (FlowFrame) -> Spins) = buildString {
        val bones = HumanoidBone.entries
        append("i,move,shown,clip,clipTime,fade,ground,x,y,z,ex,ey,ez,pitch,yaw")
        bones.forEach { append(",$it.x,$it.y,$it.z,$it.qx,$it.qy,$it.qz,$it.qw") }
        frames.forEach { f ->
            append("\n${f.index},${f.move},${f.shown},${f.clip},${f.clipTime},${f.fade},${f.grounded}")
            append(",${f.feet.x},${f.feet.y},${f.feet.z}")
            append(",${f.eye.x},${f.eye.y},${f.eye.z},${f.view.x},${f.view.y}")
            bones.forEach { b ->
                val p = places(f)[b] ?: Vector3f()
                val q = spins(f)[b] ?: Quaternionf()
                append(",${p.x},${p.y},${p.z},${q.x},${q.y},${q.z},${q.w}")
            }
        }
    }
}
