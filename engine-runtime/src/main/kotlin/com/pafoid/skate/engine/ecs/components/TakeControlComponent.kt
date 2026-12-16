package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.gameplay.camera.TakeControl
import com.pafoid.skate.engine.input.InputActionRef
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.jvm.Transient as JvmTransient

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

    @Transient @JvmTransient var controlled = false

    @Transient @JvmTransient var requested: Boolean? = null

    /** Button clicks not yet applied (the UI system clicks, the take-control system switches). */
    @Transient @JvmTransient var pendingClicks = 0

    @Transient @JvmTransient var previousSource: InputSource? = null
    @Transient @JvmTransient var previousCamera: CameraComponent? = null
    @Transient @JvmTransient var previousCameraTransform: Transform? = null
    @Transient @JvmTransient var heldFlyCameras: List<FreeFlyCameraComponent> = emptyList()

    fun take() { requested = true }

    fun release() { requested = false }

    fun toggle() { requested = !(requested ?: controlled) }
}
