package com.pafoid.skate.editor.commands.scene

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.DrivingPathComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.getAllChildren
import org.joml.Vector3f

class CreateDrivingPathCommand(
    private val name: String,
    private val points: List<Vector3f>,
    private val loop: Boolean,
    private val halfWidth: Float,
    scene: Scene,
    gameObjectManager: GameObjectManager,
) : AddBuiltObjectCommand(scene, gameObjectManager) {
    override fun build(): GameObject {
        val taken = scene.getAllChildren().map { it.name }
        val center = points.fold(Vector3f()) { sum, point -> sum.add(point) }.div(points.size.toFloat())
        val path = GameObject(if (name in taken) CopyNames.next(name, taken) else name)
            .addComponent(Transform(center))
            .addComponent(DrivingPathComponent(loop, halfWidth))
        points.forEachIndexed { i, point ->
            val place = Transform(Vector3f(point).sub(center))
            path.addChild(GameObject(PathPoints.name(i)).addComponent(place))
        }
        return path
    }

    override val labelArgs: List<Any> get() = listOf(getTargetName())
    override fun getTargetName(): String = gameObject?.name ?: name
}
