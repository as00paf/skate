package com.pafoid.skate.engine.ecs.components

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import org.joml.Vector3f

/** Put it on a child of the character. [offset] is metres, [rotationDeg] Euler XYZ. */
@Serializable
data class BoneAttachment(
    var socket: String = "",
    @Contextual val offset: Vector3f = Vector3f(),
    @Contextual val rotationDeg: Vector3f = Vector3f(),
    @Contextual val scale: Vector3f = Vector3f(1f, 1f, 1f),
) : Component()
