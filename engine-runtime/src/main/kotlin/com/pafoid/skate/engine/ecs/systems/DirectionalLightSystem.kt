package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.CameraFov
import com.pafoid.skate.engine.ecs.components.DirectionalLightComponent
import com.pafoid.skate.engine.utils.UNIT_Z
import com.pafoid.skate.engine.utils.WORLD_UP
import com.pafoid.skate.engine.utils.toRadiansF
import org.joml.Matrix4f
import org.joml.Vector3f
import org.joml.Vector4f
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

class DirectionalLightSystem(private val cameraManager: CameraManager) : System() {
    override val runsInEditMode: Boolean get() = true

    override val phase = SystemPhase.LATE_UPDATE
    override val runsAfter = listOf(CameraManager::class)

    var config: DirectionalLightComponent? = null

    private val lightView = Matrix4f()
    private val lightProjection = Matrix4f()
    private val lightTarget = Vector3f()
    private val lightUp = Vector3f(WORLD_UP)
    private val lightPosition = Vector3f()

    override fun update(dt: Float) {
        config = SceneSun.of(scene) ?: return

        if (config?.castShadows == true) {
            updateLightSpaceMatrix()
        }
    }

    /**
     * Fits a bounding sphere, rounded up to whole units, so the projection keeps its size whatever the rotation. It is
     * pulled back along the light to catch casters outside the frustum; a tight depth range keeps the depth bias
     * precise.
     */
    private fun updateLightSpaceMatrix() {
        val camera = cameraManager.camera
        val config = config ?: return
        if (abs(config.currentDirection.y) > 0.99f) {
            lightUp.set(UNIT_Z)
        } else {
            lightUp.set(WORLD_UP)
        }
        val shadowMapSize = 4096f
        if (config.autoCalculateBounds) {
            val tempProj = Matrix4f()
            val aspectRatio =
                if (camera.viewportHeight > 0) camera.viewportWidth.toFloat() / camera.viewportHeight else 16f / 9f
            tempProj.perspective(
                CameraFov.verticalFov(camera.fov * camera.zoom, camera.fovAxis, aspectRatio, camera.referenceAspect)
                    .toRadiansF(),
                aspectRatio,
                camera.nearPlane,
                config.shadowDistance
            )

            val invCameraViewProj = Matrix4f(tempProj).mul(camera.view).invert()

            val frustumCorners = arrayOf(
                Vector4f(-1f, -1f, -1f, 1f),
                Vector4f(1f, -1f, -1f, 1f),
                Vector4f(-1f, 1f, -1f, 1f),
                Vector4f(1f, 1f, -1f, 1f),
                Vector4f(-1f, -1f, 1f, 1f),
                Vector4f(1f, -1f, 1f, 1f),
                Vector4f(-1f, 1f, 1f, 1f),
                Vector4f(1f, 1f, 1f, 1f)
            )

            val frustumCenter = Vector3f()
            val worldCorners = Array(8) { Vector3f() }

            for (i in 0 until 8) {
                val corner = Vector4f(frustumCorners[i])
                invCameraViewProj.transform(corner)
                corner.div(corner.w)
                worldCorners[i].set(corner.x, corner.y, corner.z)
                frustumCenter.add(worldCorners[i])
            }
            frustumCenter.div(8f)

            var radius = 0f
            for (corner in worldCorners) {
                val dist = corner.distance(frustumCenter)
                if (dist > radius) {
                    radius = dist
                }
            }
            radius = ceil(radius.toDouble()).toFloat()

            val left = -radius
            val right = radius
            val bottom = -radius
            val top = radius

            lightTarget.set(frustumCenter)

            stabilizeProjection((radius * 2f) / shadowMapSize, lightTarget, lightUp)

            val buffer = 50f
            val distance = radius + buffer
            lightPosition.set(config.currentDirection).mul(-distance).add(lightTarget)
            lightView.setLookAt(lightPosition, lightTarget, lightUp)

            val zNear = 0.1f
            val zFar = distance + radius + 10f

            lightProjection.setOrtho(
                left, right,
                bottom, top,
                zNear, zFar
            )
            
        } else {
            lightTarget.set(cameraManager.transform.worldMatrix.getTranslation(Vector3f()))

            val left = config.orthoLeft
            val right = config.orthoRight
            val bottom = config.orthoBottom
            val top = config.orthoTop

            stabilizeProjection((right - left) / shadowMapSize, lightTarget, lightUp)

            val distance = 500f
            lightPosition.set(config.currentDirection).mul(-distance).add(lightTarget)
            lightView.setLookAt(lightPosition, lightTarget, lightUp)

            val zNear = 1.0f
            val zFar = distance + 500f

            lightProjection.setOrtho(
                left, right,
                bottom, top,
                zNear, zFar
            )
        }

        config.lightSpaceMatrix.set(lightProjection).mul(lightView)
    }

    private fun stabilizeProjection(texelSize: Float, lightTarget: Vector3f, lightUp: Vector3f) {
        val config = config ?: return
        if (config.stabilizeProjection) {
            val fixedEye = Vector3f(config.currentDirection).mul(-1f)
            val fixedView = Matrix4f().setLookAt(fixedEye, Vector3f(0f, 0f, 0f), lightUp)

            val targetInLightSpace = fixedView.transform(Vector4f(lightTarget, 1.0f))
            targetInLightSpace.x = floor((targetInLightSpace.x / texelSize).toDouble()).toFloat() * texelSize
            targetInLightSpace.y = floor((targetInLightSpace.y / texelSize).toDouble()).toFloat() * texelSize

            val snappedTarget = fixedView.invert().transform(targetInLightSpace)
            lightTarget.set(snappedTarget.x, snappedTarget.y, snappedTarget.z)
        }
    }

}
