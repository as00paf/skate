package com.pafoid.skate.editor.commands.scene

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.DrivingPathComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.gameplay.vehicle.DrivingLine
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f

class AddPathPointCommand(
    private val path: GameObject,
    after: GameObject?,
    private val position: Vector3f?,
    scene: Scene,
    gameObjectManager: GameObjectManager,
) : AddBuiltObjectCommand(scene, gameObjectManager) {
    private val index = (after?.let { path.children.indexOf(it) } ?: path.children.lastIndex) + 1

    override fun parent(): GameObject = path

    override fun index(): Int = index

    override fun build(): GameObject {
        val loop = path.getComponent<DrivingPathComponent>()?.loop == true
        val place = position?.let { path.worldMatrix().invert().transformPosition(Vector3f(it)) }
            ?: PathPoints.placeAfter(path.children, index - 1, loop)
        val taken = path.children.map { it.name }
        val name = generateSequence(path.children.size) { it + 1 }.map(PathPoints::name).first { it !in taken }
        return GameObject(name).addComponent(Transform(place))
    }

    override fun getTargetName(): String = gameObject?.name ?: path.name
}

internal object PathPoints {
    private const val FIRST_GAP = 10f

    fun name(number: Int): String = "Point_%02d".format(number)

    fun placeAfter(points: List<GameObject>, i: Int, loop: Boolean): Vector3f {
        val places = points.map { it.getComponent<Transform>()?.translation ?: Vector3f() }
        val closes = loop && places.size > 2
        return when {
            i < 0 -> Vector3f()
            i < places.lastIndex || closes -> DrivingLine.halfway(places, closes, i)
            i == 0 -> Vector3f(places[0]).add(0f, 0f, FIRST_GAP)
            else -> Vector3f(places[i]).mul(2f).sub(places[i - 1])
        }
    }
}
