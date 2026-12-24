package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.ComponentSettings
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.environment.WaterQueries
import com.pafoid.skate.engine.environment.WaterSample
import com.pafoid.skate.engine.events.Collision
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.camera.CameraSettings
import com.pafoid.skate.engine.gameplay.camera.FollowCameraRig
import com.pafoid.skate.engine.gameplay.camera.FollowCameraSettings
import com.pafoid.skate.engine.gameplay.camera.FollowTarget
import com.pafoid.skate.engine.gameplay.camera.SphereProbe
import com.pafoid.skate.engine.gameplay.camera.StaticCeilings
import com.pafoid.skate.engine.gameplay.camera.WaterSurface
import com.pafoid.skate.engine.gameplay.combat.isCorpse
import com.pafoid.skate.engine.gameplay.swim.SwimState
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
}

/**
 * Runs after the rider and board have moved and before world matrices are rebuilt, so the view uses this frame's pose.
 * An edit of the camera's settings snaps the camera to the rest pose for the new settings instead of easing toward it;
 * the first frame a camera is seen only records its settings, so loading a scene never moves a placed camera.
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
    private val sample = WaterSample()

    init {
        eventSystem?.subscribe<Collision> { impacts += it }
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
            if (!running) camera.state.initialized = false // the next Play snaps
            if (!camera.enabled) return@forEach
            val player = if (running) playerSettings() else CameraSettings.DEFAULT
            applyFov(go, camera, player)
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
            if (edited) {
                FollowCameraRig.snap(camera, pose, sphere, transform, water)
                if (!running) camera.state.initialized = false
            } else {
                FollowCameraRig.update(camera, pose, if (paused) 0f else dt, sphere, transform, water)
            }
        }
        impacts.clear()
    }
}

private class BodyProbe(
    private val arm: CameraProbe,
    private val ceilings: StaticCeilings?,
    private val own: IPhysicsBody3D?,
) : SphereProbe {
    override fun cast(from: Vector3f, to: Vector3f, radius: Float): Float? = arm.cast(from, to, radius, own)

    override fun ceiling(from: Vector3f, to: Vector3f, radius: Float): Float? = ceilings?.cast(from, to, radius, own)
}

private val FOLLOW_CAMERA_RUNTIME_FIELDS = setOf("state")

/**
 * The player's FOV on the camera object. Going back to "scene" (or out of Play) puts the authored FOV back once; with
 * no FOV setting the lens is left alone, so an inspector or cutscene edit of it still shows.
 */
internal fun applyFov(go: GameObject, camera: FollowCameraComponent, settings: CameraSettings) {
    val lens = go.getComponent<CameraComponent>() ?: return
    val state = camera.state
    val fov = settings.fov
    if (fov != null) {
        if (state.authoredFov.isNaN()) state.authoredFov = lens.fov
        lens.fov = fov
    } else if (!state.authoredFov.isNaN()) {
        lens.fov = state.authoredFov
        state.authoredFov = Float.NaN
    }
}

fun followTarget(target: GameObject): FollowTarget {
    val transform = target.getComponent<Transform>()
    val body = CharacterBodies.of(target)?.takeIf(CharacterBodies::inWorld)
    val rotation: Quaternionfc = body?.getRotation() ?: transform?.orientation ?: Quaternionf()
    val velocity = body?.let(CharacterBodies::velocity) ?: Vector3f()
    val swim = target.getComponent<SwimComponent>()?.takeIf { it.enabled && it.active }
    return FollowTarget(
        position = Vector3f(transform?.translation ?: Vector3f()),
        yaw = MotionMath.yawOfRotation(rotation),
        speed = Vector2f(velocity.x, velocity.z).length(),
        look = Vector2f(target.getComponent<InputStateComponent>()?.cameraLook ?: Vector2f()),
        preset = target.getComponent<MountRiderComponent>()?.takeIf { it.enabled }?.cameraPreset,
        swimming = swim != null,
        underwater = swim?.state?.let { it.underwater || it == SwimState.DIVE_IN } == true,
        headOut = swim?.state?.let { !it.underwater && it != SwimState.DIVE_IN },
        dead = isCorpse(target),
    )
}
