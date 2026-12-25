package com.pafoid.skate.engine.ecs

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getAllComponents
import org.joml.Vector3f

/** Play shows something before the user places a camera. Scenes that bring their own camera keep it. */
object SceneCamera {
    const val NAME = "Camera"

    val DEFAULT_POSITION: Vector3f get() = Vector3f(0f, 4f, 10f)

    fun create(isDefault: Boolean = true): GameObject = GameObject(NAME)
        .addComponent(CameraComponent.editorDefault(isDefault))
        .addComponent(Transform(DEFAULT_POSITION).apply { lookAt(Vector3f()) })

    fun addDefault(scene: Scene): Scene {
        if (scene.getAllComponents<CameraComponent>().isEmpty()) scene.addChild(create())
        return scene
    }
}
