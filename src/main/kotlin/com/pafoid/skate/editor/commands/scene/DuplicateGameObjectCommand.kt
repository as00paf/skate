package com.pafoid.skate.editor.commands.scene

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f

class DuplicateGameObjectCommand(
    private val original: GameObject,
    scene: Scene,
    gameObjectManager: GameObjectManager,
    private val offset: Vector3f = DEFAULT_OFFSET,
    private val rotationStep: Vector3f = Vector3f(),
    private val copy: (GameObject) -> GameObject,
) : AddBuiltObjectCommand(scene, gameObjectManager) {
    override fun build(): GameObject = copy(original).also { made ->
        made.name = CopyNames.next(original.name, parent().children.map { it.name })
        made.getComponent<Transform>()?.let {
            it.translation.add(offset)
            it.rotation.add(rotationStep)
        }
    }

    override fun parent(): GameObject = original.parent ?: scene

    override fun getDisplayName(): String = "Duplicate ${original.name}"
    override fun getTargetName(): String = gameObject?.name ?: original.name

    companion object {
        val DEFAULT_OFFSET: Vector3f get() = Vector3f(1f, 0f, 0f)
    }
}
