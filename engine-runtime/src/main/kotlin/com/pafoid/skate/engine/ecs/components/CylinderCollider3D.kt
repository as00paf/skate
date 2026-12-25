package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.physics3d.ColliderShape
import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import org.joml.Vector3f

@Serializable
data class CylinderCollider3D(
    @field:Range(min = 0.001, step = 0.01) var radius: Float = 0.5f,
    @field:Range(min = 0.001, step = 0.01) var height: Float = 1.0f,
    @field:Range(min = 0.0, max = 2.0, step = 1.0) var axis: Int = 1, // 0=X, 1=Y, 2=Z
    @Contextual override val offset: Vector3f = Vector3f(),
    @field:Range(min = 0.001, max = 1.0, step = 0.001) var margin: Float = 0.04f
) : Component(), Collider3D {

    override fun toShape(): ColliderShape = ColliderShape.Cylinder(radius, height, axis, margin)
}