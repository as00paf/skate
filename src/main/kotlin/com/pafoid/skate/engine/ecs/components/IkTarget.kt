package com.pafoid.skate.engine.ecs.components

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import org.joml.Vector3f

/**
 * Where a chain of an [IkSetup] reaches (position, and rotation with `alignRotation`); chains refer to it by the
 * object's name. Moving it with the normal gizmo moves the limb.
 */
@Serializable
data class IkTarget(
    var label: String = "",
    @Contextual val color: Vector3f = Vector3f(1f, 0.45f, 0.1f),
) : Component()
