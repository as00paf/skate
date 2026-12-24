package com.pafoid.skate.engine.ecs.components

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Vector3f
import kotlin.jvm.Transient as JvmTransient

@Serializable
data class PointLightComponent(
    @Contextual
    val color: Vector3f = Vector3f(1f),
    var intensity: Float = 1f,
    var constant: Float = 1f,
    var linear: Float = 0.1f,
    var quadratic: Float = 0.032f,
) : Component() {

    /** Off for short effects: a shadow means drawing the scene six more times. Not saved. */
    @Transient
    @JvmTransient
    var castsShadows = true

    override fun reset() {
        constant = 1f
        linear = 0.1f
        quadratic = 0.032f
    }
}
