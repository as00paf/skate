package com.pafoid.skate.editor.commands.scene

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.DirectionalLightComponent
import com.pafoid.skate.engine.ecs.components.PointLightComponent
import com.pafoid.skate.engine.ecs.components.SpotLightComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.render.data.LightType
import org.joml.Vector3f

class CreateLightCommand(
    private val name: String,
    private val type: LightType,
    scene: Scene,
    gameObjectManager: GameObjectManager,
    private val place: Vector3f? = null,
) : AddBuiltObjectCommand(scene, gameObjectManager) {
    override fun build(): GameObject {
        val lightObj = GameObject(name)
        val transform = Transform()
        when (type) {
            LightType.DIRECTIONAL -> {
                transform.translation.set(0f, 10f, 0f)
                transform.setEulerDegrees(-45f, 45f, 0f)
                lightObj.addComponent(DirectionalLightComponent())
            }

            LightType.POINT -> {
                transform.translation.set(0f, 5f, 0f)
                lightObj.addComponent(PointLightComponent())
            }
            LightType.SPOT -> {
                transform.translation.set(0f, 5f, 0f)
                transform.setEulerDegrees(-90f, 0f, 0f)
                lightObj.addComponent(SpotLightComponent())
            }
        }
        place?.let(transform.translation::add)
        lightObj.addComponent(transform)
        return lightObj
    }

    override fun getDisplayName(): String = "Create $name"
    override fun getTargetName(): String = name
}
