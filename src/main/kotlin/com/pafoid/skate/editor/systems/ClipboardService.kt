package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.commands.scene.DuplicateGameObjectCommand
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.keepPlace
import com.pafoid.skate.engine.getComponent
import org.joml.Matrix4f

class ClipboardService(private val serializer: Serializer) {
    private class Held(val source: GameObject, val copy: GameObject) {
        val parentWorld: Matrix4f = source.parent?.worldMatrix() ?: Matrix4f()

        fun isIn(scene: Scene) = generateSequence(source) { it.parent }.any { it === scene }
    }

    private var held: List<Held> = emptyList()
    private var lastStep: Int? = null

    fun copy(gameObjects: List<GameObject>) {
        held = gameObjects.map { Held(it, it.copy(serializer)) }
        lastStep = null
    }

    fun pasteAll(scene: Scene, parent: GameObject? = null): List<GameObject> {
        val step = lastStep?.let { it + 1 } ?: if (held.any { it.isIn(scene) }) 1 else 0
        lastStep = step
        val offset = DuplicateGameObjectCommand.DEFAULT_OFFSET.mul(step.toFloat())
        val target = parent?.worldMatrix() ?: Matrix4f()
        return held.map { from ->
            from.copy.copy(serializer).also { made ->
                made.getComponent<Transform>()?.let {
                    it.keepPlace(from.parentWorld, Matrix4f())
                    it.translation.add(offset)
                    it.keepPlace(Matrix4f(), target)
                }
            }
        }
    }
}
