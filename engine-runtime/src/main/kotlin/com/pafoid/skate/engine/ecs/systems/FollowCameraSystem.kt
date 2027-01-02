package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.ComponentSettings
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.environment.WaterQueries
import com.pafoid.skate.engine.environment.WaterSample
import com.pafoid.skate.engine.events.Collision
import com.pafoid.skate.engine.events.Teleported
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.appearance.SkeletonConfigs
import com.pafoid.skate.engine.gameplay.camera.CameraSettings
import com.pafoid.skate.engine.gameplay.camera.ChaseView
import com.pafoid.skate.engine.gameplay.camera.FollowCameraRig
import com.pafoid.skate.engine.gameplay.camera.FollowCameraSettings
import com.pafoid.skate.engine.gameplay.camera.FollowTarget
import com.pafoid.skate.engine.gameplay.camera.SphereProbe
import com.pafoid.skate.engine.gameplay.camera.StaticCeilings
import com.pafoid.skate.engine.gameplay.camera.WaterSurface
import com.pafoid.skate.engine.gameplay.combat.isCorpse
import com.pafoid.skate.engine.gameplay.swim.SwimState
import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import org.joml.Quaternionf
import org.joml.Quaternionfc
import org.joml.Vector2f
import org.joml.Vector3f

/**
 * Sphere sweep for a camera arm that ignores [exclude], the followed object's own body of any kind (a rigid body or a
 * character capsule, see [CharacterBodies.of]); fraction or null.
 */
fun interface CameraProbe {
    fun cast(from: Vector3f, to: Vector3f, radius: Float, exclude: IPhysicsBody3D?): Float?

    /** See [SphereProbe.arm]. */
    fun arm(from: Vector3f, to: Vector3f, radius: Float, exclude: IPhysicsBody3D?): Float? =
        cast(from, to, radius, exclude)
}

/**
 * Runs after the rider and board have moved and before world matrices are rebuilt, so the view uses this frame's pose.
 * An edit of the camera's settings snaps the camera to the rest pose for the new settings instead of easing toward it;
 * the first frame a camera is seen only records its settings, so loading a scene never moves a placed camera.
 * A [Teleported] target snaps the camera behind it too; during a pause that waits for the first frame after it.
 *
 * While the game runs, the player's [playerSettings] (pause menu, [FollowCameraSettings]) scale the arm, raise the
 * pivot, invert the look and set the camera object's field of view; a change shows at once, even behind the paused
 * menu. Edit mode keeps the authored camera.
 */
class FollowCameraSystem(
    private val probe: CameraProbe? = null,
    eventSystem: EventSystem? = null,
    private val waterQueries: (() -> WaterQueries?)? = null,
    private val playerSettings: () -> CameraSettings = { FollowCameraSettings.current },
    private val ceilings: StaticCeilings? = null,
) : System() {
    override val runsInEditMode: Boolean get() = true

    override val phase = SystemPhase.LATE_UPDATE
    override val runsAfter = listOf(MountFollowSystem::class)
    override val runsBefore = listOf(TransformSystem::class)
    override val runsWhilePaused: Boolean get() = true

    private val cameras = query(FollowCameraComponent::class, Transform::class)
    private val impacts = ArrayList<Collision>()
    private val teleported = ArrayList<GameObject>()
    private val sample = WaterSample()

    init {
        eventSystem?.subscribe<Collision> { impacts += it }
        eventSystem?.subscribe<Teleported> { teleported += it.target }
    }

    override fun init(scene: Scene) {
        super.init(scene)
        teleported.clear()
    }

    override fun update(dt: Float) {
        val running = scene.isRunning
        val paused = running && (scene.isPaused || scene.replay != null)
        val water = waterQueries?.invoke()?.let { queries ->
            val t = scene.getComponent<EnvironmentComponent>()?.runtime?.animationTime ?: 0f
            WaterSurface { x, z -> if (queries.sample(x, z, t, sample)) sample.surfaceY else null }
        }
        cameras.forEach { go ->
            val camera = go.getComponent<FollowCameraComponent>() ?: return@forEach
            val transform = go.getComponent<Transform>() ?: return@forEach
            val settings = ComponentSettings.of(camera, FOLLOW_CAMERA_RUNTIME_FIELDS)
            val edited = camera.state.settings.let { it != null && it != settings }
            camera.state.settings = settings
            if (!running) { // the next Play snaps
                camera.state.initialized = false
                camera.state.speedShare = 0f
                camera.state.scriptFov = Float.NaN
                camera.state.yawOffset = 0f
            }
            if (!camera.enabled) return@forEach
            val player = if (running) playerSettings() else CameraSettings.DEFAULT
            applyFov(go, camera, player, running)
            val settingsChanged = camera.state.initialized && camera.state.cameraSettings != player
            if (!running && !edited) return@forEach
            if (paused && !edited && !settingsChanged) return@forEach
            val target = scene.findFirstByName(camera.targetName, exclude = go) ?: return@forEach
            val own = CharacterBodies.of(target)
            val sphere = probe?.let { BodyProbe(it, ceilings, own) }
            val pose = followTarget(target).copy(settings = player)
            if (running && !paused) {
                impacts.forEach { if (it.self === target && it.impulse >= camera.impactShakeImpulse) camera.shake(camera.impactShake) }
            }
            if (edited || (!paused && teleported.any { it === target })) {
                FollowCameraRig.snap(camera, pose, sphere, transform, water)
                if (!running) camera.state.initialized = false
            } else {
                FollowCameraRig.update(camera, pose, if (paused) 0f else dt, sphere, transform, water)
            }
        }
        impacts.clear()
        if (!paused) teleported.clear()
    }
}

private class BodyProbe(
    private val obstacles: CameraProbe,
    private val ceilings: StaticCeilings?,
    private val own: IPhysicsBody3D?,
) : SphereProbe {
    override fun cast(from: Vector3f, to: Vector3f, radius: Float): Float? = obstacles.cast(from, to, radius, own)

    override fun arm(from: Vector3f, to: Vector3f, radius: Float): Float? = obstacles.arm(from, to, radius, own)

    override fun ceiling(from: Vector3f, to: Vector3f, radius: Float): Float? = ceilings?.cast(from, to, radius, own)

    override fun monkeyBars(from: Vector3f, to: Vector3f, radius: Float): Float? =
        ceilings?.monkeyBars(from, to, radius, own)
}

private val FOLLOW_CAMERA_RUNTIME_FIELDS = setOf("state")

/** Makes [change] without the snap of an inspector edit: the camera eases to its new settings. */
internal fun FollowCameraComponent.changeSmoothly(change: FollowCameraComponent.() -> Unit) {
    change()
    if (state.settings != null) state.settings = ComponentSettings.of(this, FOLLOW_CAMERA_RUNTIME_FIELDS)
}

/**
 * The player's FOV on the camera object, widened by a script's FOV and the camera's speed FOV while [running].
 * Without any of them, or out of Play, the authored FOV is put back once and the lens is left alone: an inspector or
 * cutscene edit of it shows.
 */
internal fun applyFov(go: GameObject, camera: FollowCameraComponent, settings: CameraSettings, running: Boolean) {
    val lens = go.getComponent<CameraComponent>() ?: return
    val state = camera.state
    val scripted = running && !state.scriptFov.isNaN()
    val widens = running && camera.speedFov > 0f
    if (settings.fov != null || scripted || widens) {
        if (state.authoredFov.isNaN()) state.authoredFov = lens.fov
        val fov = settings.fov ?: state.authoredFov
        val byScript = if (scripted) state.scriptFov - state.authoredFov else 0f
        val bySpeed = if (widens) camera.speedFov * state.speedShare else 0f
        lens.fov = ChaseView.widened(fov, state.authoredFov, byScript + bySpeed)
    } else if (!state.authoredFov.isNaN()) {
        lens.fov = state.authoredFov
        state.authoredFov = Float.NaN
    }
}

/** Zero while kinematic, as [CharacterBodies.velocity]. */
private fun turnRate(body: IPhysicsBody3D): Float =
    if (body is RigidBody3D && body.rawBody?.isKinematic == true) 0f else body.angularVelocity.y

private fun barsHeight(traversal: TraversalComponent): Float? =
    if (traversal.state == TraversalState.BARS) traversal.overheadTuning.handReach else null

private fun wayDown(traversal: TraversalComponent?): Float? = traversal?.descent?.edge?.yaw

/** Metres over the edge he goes down from: the view stays clear of it until the camera is round. */
private const val OVER_EDGE = 0.5f

private fun bodyMiddle(traversal: TraversalComponent, feet: Float): Vector3f? = when (traversal.state) {
    TraversalState.SWING ->
        traversal.barHold?.let { it.hands.sub(it.feet(traversal.overheadTuning.handReach), Vector3f()).mul(0.5f) }
    TraversalState.GRAB, TraversalState.HANG, TraversalState.SHIMMY, TraversalState.HOP ->
        Vector3f(0f, traversal.ledgeTuning.hangDrop / 2f, 0f)
    TraversalState.GET_DOWN -> traversal.descent?.let {
        Vector3f(0f, maxOf(it.edge.edge.y + OVER_EDGE - feet, traversal.ledgeTuning.hangDrop / 2f), 0f)
    }
    else -> null
}

private fun eyesOf(target: GameObject): Vector3f? {
    val transform = target.getComponent<Transform>()
    val pose = target.getComponent<SkeletonComponent>()?.pose
    if (transform == null || pose == null) return null
    val config = runCatching { SkeletonConfigs.resolve(SkeletonConfigs.configOf(target), pose.skeleton) }.getOrNull()
    return config?.config?.socket("eyes")?.let { socket ->
        config.boneOf(socket.name)?.let(pose.globalTransforms::getOrNull)
            ?.transformPosition(Vector3f(socket.offset))?.mul(transform.scale)?.rotate(transform.orientation)
    }
}

private fun isUnder(state: SwimState): Boolean = state.underwater || state == SwimState.DIVE_IN

fun followTarget(target: GameObject): FollowTarget {
    val transform = target.getComponent<Transform>()
    val body = CharacterBodies.of(target)?.takeIf(CharacterBodies::inWorld)
    val rotation: Quaternionfc = body?.getRotation() ?: transform?.orientation ?: Quaternionf()
    val velocity = body?.let(CharacterBodies::velocity) ?: Vector3f()
    val swim = target.getComponent<SwimComponent>()?.takeIf { it.enabled && it.active }
    val traversal = target.getComponent<TraversalComponent>()
    val feet = Vector3f(transform?.translation ?: Vector3f())
    return FollowTarget(
        position = feet,
        yaw = wayDown(traversal) ?: MotionMath.yawOfRotation(rotation),
        speed = Vector2f(velocity.x, velocity.z).length(),
        look = Vector2f(target.getComponent<InputStateComponent>()?.cameraLook ?: Vector2f()),
        preset = target.getComponent<MountRiderComponent>()?.takeIf { it.enabled }?.cameraPreset,
        swimming = swim != null,
        underwater = swim?.state?.let(::isUnder) == true,
        headOut = swim?.state?.let { !isUnder(it) },
        dead = isCorpse(target),
        turnRate = body?.let(::turnRate) ?: 0f,
        barsHeight = traversal?.let(::barsHeight),
        bodyMiddle = traversal?.let { bodyMiddle(it, feet.y) },
        eyes = if (swim == null) eyesOf(target) else null,
        behindCorner = traversal?.behindCorner == true,
    )
}
