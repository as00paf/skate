package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CameraCycleComponent
import com.pafoid.skate.engine.ecs.components.ComponentSettings
import com.pafoid.skate.engine.ecs.components.FirstPersonCameraComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.camera.CameraCycle
import com.pafoid.skate.engine.gameplay.camera.FirstPersonCameraRig
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.InputReader
import com.pafoid.skate.engine.ui.UIButtonComponent

/**
 * Runtime camera switching (GPL-22), in editor Play and the game:
 * - each [CameraCycleComponent] binds its UI button by name and reads its input action; every press makes the next
 *   camera of its list the active one, through [switchTo] (the engine publishes `CameraAction.SetCamera`). The
 *   current position in the cycle is the [activeCamera], so Restart or Stop/Play, which reselect the default
 *   camera, never leave the cycle out of step;
 * - drives every [FirstPersonCameraComponent] (see [FirstPersonCameraRig]); the active one, in a running scene, turns
 *   its target's look input into the camera's pitch and, while the target walks, its heading, and writes them as the
 *   target's aim ([PlayerController.aimYaw], [PlayerController.aimPitch], GPL-73).
 *
 * In edit mode nothing switches and first-person cameras stay where they were placed; in a paused Play nothing switches
 * either (clicks wait for Resume) and cameras hold still. In every mode an edit of a camera's settings shows on the
 * next frame (ECS-21): the camera snaps to the pose for the new settings instead of easing toward it (or not moving).
 * The first frame a camera is seen only records its settings, so loading a scene never moves a placed camera.
 */
class CameraCycleSystem(
    private val reader: InputReader?,
    private val activeCamera: () -> CameraComponent?,
    private val switchTo: (CameraComponent, Transform?) -> Unit,
) : System() {

    override val phase = SystemPhase.LATE_UPDATE
    override val runsAfter = listOf(MountFollowSystem::class)
    override val runsBefore = listOf(TransformSystem::class)
    override val runsWhilePaused: Boolean get() = true

    private val cycles = query(CameraCycleComponent::class)
    private val firstPerson = query(FirstPersonCameraComponent::class, Transform::class)
    private val buttons = query(UIButtonComponent::class)

    override fun update(dt: Float) {
        bindButtons()
        val running = scene.isRunning
        val paused = running && scene.isPaused
        if (!running) cycles.forEach { it.getComponent<CameraCycleComponent>()?.pendingClicks = 0 }
        else if (!paused) switchCameras()
        firstPerson.forEach { go ->
            val camera = go.getComponent<FirstPersonCameraComponent>() ?: return@forEach
            val transform = go.getComponent<Transform>() ?: return@forEach
            val settings = ComponentSettings.of(camera, RUNTIME_FIELDS)
            val edited = camera.state.settings.let { it != null && it != settings }
            camera.state.settings = settings
            if (!running) camera.state.initialized = false // the next Play snaps
            if (!camera.enabled) return@forEach
            if (!running && !edited) return@forEach
            if (paused && !edited) return@forEach
            val target = scene.findFirstByName(camera.targetName, exclude = go) ?: return@forEach
            val pose = followTarget(target)
            if (edited) {
                FirstPersonCameraRig.snap(camera, pose, transform)
                if (!running) camera.state.initialized = false
                aim(camera, target, looking = false, steering = false)
            } else {
                val looking = running && camera.look && go.getComponent<CameraComponent>().let { it != null && it === activeCamera() }
                val steering = looking && walks(target)
                FirstPersonCameraRig.update(camera, pose, dt, transform, looking, steering)
                aim(camera, target, looking, steering)
            }
        }
    }

    /**
     * Writes [camera]'s look as [target]'s aim (GPL-73): the heading while it [steering] (walking), the pitch while
     * [looking]; clears the aim this camera wrote once it stops looking.
     */
    private fun aim(camera: FirstPersonCameraComponent, target: GameObject, looking: Boolean, steering: Boolean) {
        val s = camera.state
        if (!looking && !s.aiming) return
        val controller = target.getComponent<PlayerController>() ?: return
        controller.aimYaw = if (steering) s.lookYaw else Float.NaN
        controller.aimPitch = if (looking) s.lookPitch else Float.NaN
        s.aiming = looking
    }

    /** [target] walks: its locomotion moves it (not riding, swimming or in a parkour move), so it can face the look. */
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

    /**
     * Camera objects of [cycle] found in the scene, in cycle order (missing names and non-camera objects are skipped).
     * Looked up by name rather than through `Component.gameObject`, which a freshly decoded scene may not have set.
     */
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

    /** Binds every unbound button that a cycle names (cheap: only buttons with no handler are looked at). */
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

/** Runtime state, not settings. */
private val RUNTIME_FIELDS = setOf("state")
