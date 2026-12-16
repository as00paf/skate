package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.gameplay.camera.CameraCycle
import com.pafoid.skate.engine.input.InputActionRef
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.jvm.Transient as JvmTransient

@Serializable
class CameraCycleComponent(
    var cameraNames: String = "",
    @GameObjectRef var buttonName: String = "",
    @InputActionRef var actionId: String = CameraCycle.ACTION,
) : Component() {
    /** Button clicks not yet applied (clicks arrive from the UI system, the switch happens in the cycle system). */
    @Transient @JvmTransient var pendingClicks = 0
}
