package com.pafoid.skate.editor.commands.scene

import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.editor.data.PrimitiveType
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CapsuleCollider3D
import com.pafoid.skate.engine.ecs.components.CylinderCollider3D
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import org.joml.Vector3f

/**
 * A primitive: its mesh, a collider that fits the mesh (it scales with the Transform, like the mesh) and, unless [body]
 * is null, a [RigidBody3D] of that type.
 */
class CreatePrimitiveCommand(
    private val name: String,
    private val type: PrimitiveType,
    private val halfExtents: Vector3f,
    scene: Scene,
    gameObjectManager: GameObjectManager,
    private val assetsManager: AssetsManager,
    private val body: BodyType? = BodyType.Static,
) : AddBuiltObjectCommand(scene, gameObjectManager) {
    override fun build(): GameObject {
        val primitive = GameObject(name)
        val transform = Transform()
        transform.translation.set(0f, 1f, 0f)
        transform.scale.set(halfExtents)
        primitive.addComponent(transform)
        val material = Material(baseColorFactor = 1f)
        val baseModel = when (type) {
            PrimitiveType.PLANE -> assetsManager.loadModel(EngineDefaults.Models.CUBE)
            PrimitiveType.CUBE -> assetsManager.loadModel(EngineDefaults.Models.CUBE)
            PrimitiveType.CYLINDER -> assetsManager.loadModel(EngineDefaults.Models.CYLINDER)
            PrimitiveType.SPHERE -> assetsManager.loadModel(EngineDefaults.Models.SPHERE)
        }
        val model = `3dModel`(path = baseModel.path, mesh = baseModel.mesh)
        val renderComponent = RenderComponent(model, material = material)
        primitive.addComponent(renderComponent)
        addCollider(primitive, type)
        body?.let { primitive.addComponent(RigidBody3D(bodyType = it)) }
        return primitive
    }

    companion object {
        /**
         * Sized to the engine's meshes at scale 1: the cube spans ±1, the sphere has a radius of 0.7, the cylinder a
         * radius of 1 and a height of 2.85. Added by concrete type: `addComponent` replaces the components of its type.
         */
        fun addCollider(primitive: GameObject, type: PrimitiveType) {
            when (type) {
                PrimitiveType.PLANE, PrimitiveType.CUBE -> primitive.addComponent(BoxCollider3D(Vector3f(1f, 1f, 1f)))
                // No sphere collider: a capsule with almost no straight part (zero is refused by some backends).
                PrimitiveType.SPHERE -> primitive.addComponent(CapsuleCollider3D(radius = 0.7f, height = 0.01f))
                PrimitiveType.CYLINDER -> primitive.addComponent(CylinderCollider3D(radius = 1f, height = 2.85f))
            }
        }
    }

    override fun getDisplayName(): String = "Create $name"
    override fun getTargetName(): String = name
}
