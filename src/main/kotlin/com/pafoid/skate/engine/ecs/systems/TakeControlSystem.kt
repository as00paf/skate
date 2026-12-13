package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.FreeFlyCameraComponent
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.TakeControlComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.gameplay.camera.TakeControl
import com.pafoid.skate.engine.getAllComponents
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.InputReader
import com.pafoid.skate.engine.ui.UIButtonComponent
import org.joml.Vector3f
import kotlin.reflect.KClass

/**
 * A press of an action several characters share gives back the controlled one, else takes the one nearest the active
 * camera. Only one character is controlled at a time: taking one gives the other back. When the scene stops, a
 * controlled character is given back (the editor restores the scene's cameras itself). In a paused Play nothing
 * switches; clicks and presses wait.
 */
class TakeControlSystem(
    private val reader: InputReader?,
    private val activeCamera: () -> CameraComponent?,
    private val switchTo: (CameraComponent, Transform?) -> Unit,
) : System(priority = ExecutionPriority.EARLY) {

    // Early, so the source and the held free-fly cameras are set before this frame's input is sampled and flown.
    override val runsAfter: List<KClass<out System>> get() = listOf(InputSystem::class)
    override val runsBefore: List<KClass<out System>> get() = listOf(InputSampleSystem::class)

    private val characters = query(TakeControlComponent::class)
    private val flyCameras = query(FreeFlyCameraComponent::class)
    private val buttons = query(UIButtonComponent::class)

    override fun update(dt: Float) {
        bindButtons()
        if (!scene.isRunning) {
            characters.forEach { go ->
                val c = go.getComponent<TakeControlComponent>() ?: return@forEach
                c.pendingClicks = 0
                c.requested = null
                if (c.controlled) giveBack(go, c, switchCamera = false, stopping = true)
            }
            return
        }
        if (scene.isPaused) return
        val pressed = HashSet<String>()
        characters.forEach { go ->
            val c = go.getComponent<TakeControlComponent>()?.takeIf { it.enabled } ?: return@forEach
            if (c.actionId.isNotEmpty() && c.actionId !in pressed && reader?.wasActionPressed(c.actionId) == true) pressed += c.actionId
            var want = c.requested ?: c.controlled
            c.requested = null
            if (c.pendingClicks % 2 == 1) want = !want
            c.pendingClicks = 0
            apply(go, c, want)
        }
        pressed.forEach(::press)
    }

    private fun press(action: String) {
        val sharing = characters.entities.filter { go -> go.getComponent<TakeControlComponent>()?.let { it.enabled && it.actionId == action } == true }
        sharing.firstOrNull { it.getComponent<TakeControlComponent>()!!.controlled }?.let {
            apply(it, it.getComponent<TakeControlComponent>()!!, false)
            return
        }
        val view = activeCamera()?.gameObject?.getComponent<Transform>()?.translation ?: Vector3f()
        val index = TakeControl.nearest(sharing.map { it.getComponent<Transform>()?.translation ?: Vector3f() }, view)
        if (index >= 0) apply(sharing[index], sharing[index].getComponent<TakeControlComponent>()!!, true)
    }

    private fun apply(go: GameObject, c: TakeControlComponent, want: Boolean) {
        if (want && !c.controlled) take(go, c) else if (!want && c.controlled) giveBack(go, c, switchCamera = true)
    }

    private fun take(go: GameObject, c: TakeControlComponent) {
        val input = go.getComponent<InputStateComponent>() ?: return
        // One character at a time: the camera to give back is the one active before the first take.
        var before = activeCamera()
        var beforeTransform = before?.gameObject?.getComponent<Transform>()
        characters.forEach { other ->
            val o = other.getComponent<TakeControlComponent>() ?: return@forEach
            if (o === c || !o.controlled) return@forEach
            before = o.previousCamera
            beforeTransform = o.previousCameraTransform
            giveBack(other, o, switchCamera = false)
        }
        c.previousSource = input.source
        input.source = InputSource.LOCAL
        c.previousCamera = before
        c.previousCameraTransform = beforeTransform
        c.heldFlyCameras = flyCameras.entities.mapNotNull { it.getComponent<FreeFlyCameraComponent>()?.takeIf { f -> f.enabled } }
        c.heldFlyCameras.forEach { it.enabled = false }
        c.controlled = true
        followCamera(go, c)?.let { (camera, transform) ->
            camera.gameObject?.getComponent<FollowCameraComponent>()?.state?.initialized = false
            if (camera !== activeCamera()) switchTo(camera, transform)
        }
    }

    private fun giveBack(go: GameObject, c: TakeControlComponent, switchCamera: Boolean, stopping: Boolean = false) {
        go.getComponent<InputStateComponent>()?.let { it.source = TakeControl.releasedSource(c.previousSource, c.releaseSource, stopping) }
        c.heldFlyCameras.forEach { it.enabled = true }
        val camera = c.previousCamera
        if (switchCamera && camera != null && camera !== activeCamera()) switchTo(camera, c.previousCameraTransform)
        c.controlled = false
        c.previousSource = null
        c.previousCamera = null
        c.previousCameraTransform = null
        c.heldFlyCameras = emptyList()
    }

    /** Null when there is none: control is still taken, the view stays. */
    fun followCamera(go: GameObject, c: TakeControlComponent): Pair<CameraComponent, Transform?>? {
        val named = c.cameraName.takeIf { it.isNotBlank() }?.let { scene.findFirstByName(it) }
        val camera = named ?: scene.getAllComponents<FollowCameraComponent>()
            .firstOrNull { it.targetName == go.name && it.gameObject?.getComponent<CameraComponent>() != null }?.gameObject
        val component = camera?.getComponent<CameraComponent>() ?: return null
        return component to camera.getComponent<Transform>()
    }

    private fun bindButtons() {
        val all = characters.entities
        if (all.isEmpty()) return
        buttons.forEach { go ->
            val button = go.getComponent<UIButtonComponent>() ?: return@forEach
            if (button.onClick != null) return@forEach
            val c = all.firstNotNullOfOrNull { t ->
                t.getComponent<TakeControlComponent>()?.takeIf { it.buttonName.isNotEmpty() && it.buttonName == go.name }
            } ?: return@forEach
            button.onClick = { c.pendingClicks++ }
        }
    }
}
