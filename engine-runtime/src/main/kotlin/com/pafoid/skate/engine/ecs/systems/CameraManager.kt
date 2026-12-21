package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CameraFov
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.CameraAction
import com.pafoid.skate.engine.getAllComponents
import com.pafoid.skate.engine.getComponent
import org.joml.Matrix4f
import org.joml.Vector3f

class CameraManager(
    eventSystem: EventSystem,
) : System(priority = SystemManager.ExecutionPriority.EARLY) {
    override val runsInEditMode: Boolean get() = true

    override val phase = SystemPhase.LATE_UPDATE
    override val runsAfter = listOf(TransformSystem::class)
    override val runsWhilePaused get() = true

    var camera = CameraComponent()
    var transform = Transform()

    init {
        eventSystem.subscribe<CameraAction.SetCamera> { event ->
            camera = event.camera
            event.transform?.let { transform = it }
        }
    }

    override fun init(scene: Scene) {
        super.init(scene)
        val sceneCameras = scene.getAllComponents<CameraComponent>()
        val defaultCamera = sceneCameras.firstOrNull { it.isDefault } ?: sceneCameras.firstOrNull()
        defaultCamera?.let {
            camera = it
            it.gameObject?.getComponent<Transform>()?.let { t -> transform = t }
        }
    }

    override fun update(dt: Float) {
        calculateForwardAndRight()
        calculateProjection()
        calculateView()
    }

    private fun calculateProjection() {
        with(camera) {
            CameraFov.projection(this, projection)
            Matrix4f(projection).invert(inverseProjection)
        }
    }

    private fun calculateView() {
        with(camera) {
            view.rotation(transform.orientation)

            val negativeCameraPos = Vector3f(transform.worldMatrix.getTranslation(Vector3f())).negate()
            view.translate(negativeCameraPos)
            Matrix4f(view).invert(inverseView)
        }
    }

    private fun calculateForwardAndRight(): Pair<Vector3f, Vector3f> {
        with(camera) {
            camForward.set(Vector3f(0f, 0f, -1f))
            val viewInv = Matrix4f(inverseView)
            viewInv.transformDirection(camForward)
            camForward.y = 0f
            camForward.normalize()

            camRight.set(Vector3f(1f, 0f, 0f))
            viewInv.transformDirection(camRight)
            camRight.y = 0f
            camRight.normalize()

            return camForward to camRight
        }
    }
}
