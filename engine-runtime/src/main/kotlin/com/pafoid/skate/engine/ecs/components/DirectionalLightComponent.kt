package com.pafoid.skate.engine.ecs.components

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Matrix4f
import org.joml.Vector3f
import kotlin.jvm.Transient as JvmTransient

/**
 * Normally the scene's sun. [com.pafoid.skate.engine.ecs.SceneSun] finds the active one. [direction], [color] and
 * [intensity] are the saved light; what lights the scene is [currentDirection], [currentColor] and
 * [currentIntensity], which differ from them while a [DayNightCycleComponent] drives the sun.
 */
@Serializable
data class DirectionalLightComponent(
    @Contextual
    val direction: Vector3f = Vector3f(-1f, -1f, -1f),
    @Contextual
    val color: Vector3f = Vector3f(1f, 0.95f, 0.8f),
    var intensity: Float = 1f,
    @Transient
    val lightSpaceMatrix: Matrix4f = Matrix4f(),
    var orthoLeft: Float = -20f,
    var orthoRight: Float = 20f,
    var orthoBottom: Float = -20f,
    var orthoTop: Float = 20f,
    var orthoNear: Float = 0.1f,
    var orthoFar: Float = 100f,
    var shadowDistance: Float = 50f,
    var autoCalculateBounds: Boolean = true,
    var stabilizeProjection: Boolean = true,
    var depthBias: Float = 0.001f,
    var slopeScaledBias: Float = 0.002f,
    var castShadows: Boolean = true
) : Component() {

    @Transient
    @JvmTransient
    private val driven = SunLight()

    @Transient
    @JvmTransient
    var isDriven: Boolean = false
        private set

    val currentDirection: Vector3f get() = if (isDriven) driven.direction else direction
    val currentColor: Vector3f get() = if (isDriven) driven.color else color
    val currentIntensity: Float get() = if (isDriven) driven.intensity else intensity

    /** Lights the scene with the returned light, for the caller to fill in, until [release]. */
    fun drive(): SunLight {
        isDriven = true
        return driven
    }

    fun release() {
        isDriven = false
    }
}
