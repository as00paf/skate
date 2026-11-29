package com.pafoid.skate.engine.ecs

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getAllComponents
import org.joml.Vector3f

/**
 * The camera new scenes start with (ECS-22): a default [CameraComponent] up and back from the origin, looking at it,
 * so Play shows something before the user places a camera. Scenes that bring their own camera keep it.
 */
object SceneCamera {
    const val NAME = "Camera"

    /** Where new scenes put their camera: above and behind the origin, which it looks at. */
    val DEFAULT_POSITION: Vector3f get() = Vector3f(0f, 4f, 10f)

    /** A new [NAME] entity at [DEFAULT_POSITION], the scene's default camera, looking at the origin. */
    fun create(): GameObject = GameObject(NAME)
        .addComponent(CameraComponent(isDefault = true))
        .addComponent(Transform(DEFAULT_POSITION).apply { lookAt(Vector3f()) })

    /** Adds [create] to [scene] when it has no camera yet. */
    fun addDefault(scene: Scene): Scene {
        if (scene.getAllComponents<CameraComponent>().isEmpty()) scene.addChild(create())
        return scene
    }
}
