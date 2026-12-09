package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.gameplay.camera.TakeControl
import com.pafoid.skate.engine.input.InputActionRef
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * "Take control" of a character while the scene runs (GPL-62, PHY-19 §5.5); `TakeControlSystem` drives it. Taking
 * control switches the character's Input State source to Local, so WASD walks it. It makes its follow camera the active
 * camera, and the free-fly cameras hold still. Giving control back restores the source it had (None for a showcase
 * puppet, or [releaseSource]) and the camera that was active before.
 *
 * Toggled by the [actionId] input action (when several characters use the same action, a press takes the one nearest
 * the view), by a click on the runtime UI button named [buttonName], or from a script with [take], [release] and
 * [toggle].
 */
@Serializable
class TakeControlComponent(
    /** The camera that follows this character; empty: a camera whose Follow Camera targets it. */
    @GameObjectRef var cameraName: String = "",
    /** Input action that takes or gives back control; empty for none. */
    @InputActionRef var actionId: String = TakeControl.ACTION,
    /** Runtime UI button that takes or gives back control; empty for none. */
    @GameObjectRef var buttonName: String = "",
    /**
     * The input source the character gets when control is given back during Play (INP-25), for example AI so an enemy
     * fights again. None: the source it had before it was taken. Stop always restores that one.
     */
    var releaseSource: InputSource = InputSource.NONE,
) : Component() {

    /** True while this character has the player's input and camera. */
    @Transient @kotlin.jvm.Transient var controlled = false

    /** What a script asked for since the last frame (null: nothing). */
    @Transient @kotlin.jvm.Transient var requested: Boolean? = null

    /** Button clicks not yet applied (the UI system clicks, the take-control system switches). */
    @Transient @kotlin.jvm.Transient var pendingClicks = 0

    /** What taking control changed, to put back when it is given back. */
    @Transient @kotlin.jvm.Transient var previousSource: InputSource? = null
    @Transient @kotlin.jvm.Transient var previousCamera: CameraComponent? = null
    @Transient @kotlin.jvm.Transient var previousCameraTransform: Transform? = null
    @Transient @kotlin.jvm.Transient var heldFlyCameras: List<FreeFlyCameraComponent> = emptyList()

    /** Takes control of this character on the next frame. */
    fun take() { requested = true }

    /** Gives control back on the next frame. */
    fun release() { requested = false }

    /** Takes control, or gives it back when it has it. */
    fun toggle() { requested = !(requested ?: controlled) }
}
