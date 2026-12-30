package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import org.joml.Vector3f

internal class RacingProps(assetsPrefix: String) {
    private val models = "$assetsPrefix${AssetFolder.MODELS.dirName}"

    fun pack(name: String) = RenderComponent(`3dModel`("$models/$name.glb"))

    fun drawn(name: String, material: Material) = RenderComponent(`3dModel`("$models/$name.obj"), material)

    fun prop(name: String, at: Vector3f, render: RenderComponent, yaw: Float = 0f, scale: Vector3f = Vector3f(1f)) =
        GameObject(name).addComponent(Transform(at, scale, Vector3f(0f, yaw, 0f))).addComponent(render)

    fun lamp(name: String, x: Float, z: Float, yaw: Float = 0f) =
        prop(name, Vector3f(x, 0f, z), pack(RacingModels.STREETLIGHT), yaw, Vector3f(LAMP_SCALE))

    fun building(name: String, index: Int, x: Float, z: Float, yaw: Float = 0f): GameObject {
        val models = RacingBuildings.MODELS.keys.toList()
        val render = drawn(models[index % models.size], Material(roughnessFactor = 0.7f))
        return prop(name, Vector3f(x, 0f, z), render, yaw)
    }

    private companion object {
        const val LAMP_SCALE = 6f
    }
}
