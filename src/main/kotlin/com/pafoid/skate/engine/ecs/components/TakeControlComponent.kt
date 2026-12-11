package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.gameplay.camera.TakeControl
import com.pafoid.skate.engine.input.InputActionRef
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * Giving control back restores the source it had (None for a showcase puppet, or [releaseSource]) and the camera that
 * was active before. When several characters use the same [actionId], a press takes the one nearest the view.
 */
@Serializable
class TakeControlComponent(
    /** The camera that follows this character; empty: a camera whose Follow Camera targets it. */
    @GameObjectRef var cameraName: String = "",
    @InputActionRef var actionId: String = TakeControl.ACTION,
    @GameObjectRef var buttonName: String = "",
    /**
     * The input source the character gets when control is given back during Play, for example AI so an enemy fights
     * again. None: the source it had before it was taken. Stop always restores that one.
     */
    var releaseSource: InputSource = InputSource.NONE,
) : Component() {

    @Transient @kotlin.jvm.Transient var controlled = false

    @Transient @kotlin.jvm.Transient var requested: Boolean? = null

    /** Button clicks not yet applied (the UI system clicks, the take-control system switches). */
    @Transient @kotlin.jvm.Transient var pendingClicks = 0

    @Transient @kotlin.jvm.Transient var previousSource: InputSource? = null
    @Transient @kotlin.jvm.Transient var previousCamera: CameraComponent? = null
    @Transient @kotlin.jvm.Transient var previousCameraTransform: Transform? = null
    @Transient @kotlin.jvm.Transient var heldFlyCameras: List<FreeFlyCameraComponent> = emptyList()

    fun take() { requested = true }

    fun release() { requested = false }

    fun toggle() { requested = !(requested ?: controlled) }
}
