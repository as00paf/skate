package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CameraCycleComponent
import com.pafoid.skate.engine.ecs.components.ComponentSettings
import com.pafoid.skate.engine.ecs.components.FirstPersonCameraComponent
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.events.Exploded
import com.pafoid.skate.engine.gameplay.camera.CameraCycle
import com.pafoid.skate.engine.gameplay.camera.FirstPersonCameraRig
import com.pafoid.skate.engine.gameplay.camera.FirstPersonEffects
import com.pafoid.skate.engine.gameplay.camera.FirstPersonLook
import com.pafoid.skate.engine.gameplay.camera.LookSettings
import com.pafoid.skate.engine.gameplay.weapons.AimDownSights
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.InputReader
import com.pafoid.skate.engine.ui.UIButtonComponent
import org.joml.Vector2f

/**
 * The current position in a cycle is the [activeCamera], so Restart or Stop/Play, which reselect the default camera,
 * never leave the cycle out of step. In a paused Play nothing switches (clicks wait for Resume). An edit of a camera's
 * settings snaps the camera to the pose for the new settings instead of easing toward it; the first frame a camera is
 * seen only records its settings, so loading a scene never moves a placed camera.
 */
class CameraCycleSystem(
    private val reader: InputReader?,
    private val activeCamera: () -> CameraComponent?,
    events: EventSystem? = null,
    private val lookSettings: () -> LookSettings = { FirstPersonLook.current },
    private val switchTo: (CameraComponent, Transform?) -> Unit,
) : System() {
    override val runsInEditMode: Boolean get() = true

    override val phase = SystemPhase.LATE_UPDATE
    override val runsAfter = listOf(MountFollowSystem::class)
    override val runsBefore = listOf(TransformSystem::class)
    override val runsWhilePaused: Boolean get() = true

    private val cycles = query(CameraCycleComponent::class)
    private val firstPerson = query(FirstPersonCameraComponent::class, Transform::class)
    private val buttons = query(UIButtonComponent::class)
    private val blasts = ArrayList<Exploded>()

    init {
        events?.subscribe<Exploded> { blasts += it }
    }

    override fun update(dt: Float) {
        bindButtons()
        val running = scene.isRunning
        val paused = running && (scene.isPaused || scene.replay != null)
        if (!running) cycles.forEach { it.getComponent<CameraCycleComponent>()?.pendingClicks = 0 }
        else if (!paused) switchCameras()
        firstPerson.forEach { go ->
            val camera = go.getComponent<FirstPersonCameraComponent>() ?: return@forEach
            val transform = go.getComponent<Transform>() ?: return@forEach
            val settings = ComponentSettings.of(camera, RUNTIME_FIELDS)
            val edited = camera.state.settings.let { it != null && it != settings }
            camera.state.settings = settings
            if (!running) stop(go, camera)
            if (!camera.enabled) return@forEach
            if (!running && !edited) return@forEach
            if (paused && !edited) return@forEach
            val target = scene.findFirstByName(camera.targetName, exclude = go) ?: return@forEach
            val sights = target.getComponent<PlayerController>()?.sights
            if (edited) {
                FirstPersonCameraRig.snap(camera, followTarget(target), transform)
                if (!running) camera.state.initialized = false
                aim(camera, target, looking = false, steering = false)
            } else {
                val looking = running && camera.look && go.getComponent<CameraComponent>().let { it != null && it === activeCamera() }
                val steering = looking && walks(target)
                val pose = followTarget(target).let { it.copy(look = scaledLook(target, it.look, sights)) }
                camera.state.kick += sights?.kick ?: 0f
                blasts.forEach {
                    val distance = transform.translation.distance(it.point)
                    camera.shake(FirstPersonEffects.blastShake(camera, distance, it.radius))
                }
                FirstPersonCameraRig.update(camera, pose, dt, transform, looking, steering)
                aim(camera, target, looking, steering)
                val zoom = sights?.zoom?.takeIf { looking } ?: 1f
                go.getComponent<CameraComponent>()?.let { FirstPersonEffects.zoom(it, camera, zoom) }
            }
        }
        blasts.clear()
    }

    private fun stop(go: GameObject, camera: FirstPersonCameraComponent) {
        camera.state.initialized = false
        camera.state.kick = 0f
        camera.state.trauma = 0f
        go.getComponent<CameraComponent>()?.let { FirstPersonEffects.zoom(it, camera, 1f) }
    }

    private fun scaledLook(target: GameObject, look: Vector2f, sights: AimDownSights?): Vector2f {
        val mouse = target.getComponent<InputStateComponent>()?.mouseLook ?: Vector2f()
        return lookSettings().scaled(look, mouse, sights?.raised ?: 0f, sights?.zoom ?: 1f)
    }

    /**
     * The heading while it [steering] (walking), the pitch while [looking]; clears the aim this camera wrote once it
     * stops looking.
     */
    private fun aim(camera: FirstPersonCameraComponent, target: GameObject, looking: Boolean, steering: Boolean) {
        val s = camera.state
        if (!looking && !s.aiming) return
        val controller = target.getComponent<PlayerController>() ?: return
        controller.aimYaw = if (steering) s.lookYaw else Float.NaN
        controller.aimPitch = if (looking) s.aimPitch else Float.NaN
        s.aiming = looking
    }

    private fun walks(target: GameObject): Boolean =
        target.getComponent<PlayerController>()?.enabled == true &&
            target.getComponent<LocomotionComponent>()?.enabled == true &&
            target.getComponent<MountRiderComponent>()?.let { it.enabled && it.mounted } != true &&
            target.getComponent<SwimComponent>()?.let { it.enabled && it.active } != true &&
            target.getComponent<TraversalComponent>()?.let { it.enabled && it.active } != true

    private fun switchCameras() {
        cycles.forEach { go ->
            val cycle = go.getComponent<CameraCycleComponent>() ?: return@forEach
            if (!cycle.enabled) return@forEach
            var presses = cycle.pendingClicks
            cycle.pendingClicks = 0
            if (cycle.actionId.isNotEmpty() && reader?.wasActionPressed(cycle.actionId) == true) presses++
            if (presses > 0) advance(cycle, presses)
        }
    }

    /** Looked up by name rather than through `Component.gameObject`, which a freshly decoded scene may not have set. */
    fun camerasOf(cycle: CameraCycleComponent): List<Pair<GameObject, CameraComponent>> =
        CameraCycle.parseNames(cycle.cameraNames).mapNotNull { name ->
            scene.findFirstByName(name)?.let { go -> go.getComponent<CameraComponent>()?.let { go to it } }
        }

    private fun advance(cycle: CameraCycleComponent, presses: Int) {
        val cameras = camerasOf(cycle)
        if (cameras.isEmpty()) return
        val active = activeCamera()
        var index = cameras.indexOfFirst { it.second === active }
        repeat(presses) { index = CameraCycle.next(index, cameras.size) }
        val (go, next) = cameras[index]
        if (next === active) return
        go.getComponent<FirstPersonCameraComponent>()?.state?.initialized = false
        switchTo(next, go.getComponent<Transform>())
    }

    private fun bindButtons() {
        val all = cycles.entities
        if (all.isEmpty()) return
        buttons.forEach { go ->
            val button = go.getComponent<UIButtonComponent>() ?: return@forEach
            if (button.onClick != null) return@forEach
            val cycle = all.firstNotNullOfOrNull { c ->
                c.getComponent<CameraCycleComponent>()?.takeIf { it.buttonName.isNotEmpty() && it.buttonName == go.name }
            } ?: return@forEach
            button.onClick = { cycle.pendingClicks++ }
        }
    }
}

private val RUNTIME_FIELDS = setOf("state")
