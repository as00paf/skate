package com.pafoid.skate.editor.commands.scene

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.requireComponent
import org.joml.Vector3f
import kotlin.math.pow

data class ArrayStep(
    val count: Int,
    val offset: Vector3f,
    val rotation: Vector3f = Vector3f(),
    val scale: Vector3f = Vector3f(1f),
) {
    fun transformOf(original: Transform, i: Int): Transform = Transform().apply {
        copyFrom(original)
        translation.add(Vector3f(offset).mul(i.toFloat()))
        rotation.add(Vector3f(this@ArrayStep.rotation).mul(i.toFloat()))
        scale.mul(this@ArrayStep.scale.x.pow(i), this@ArrayStep.scale.y.pow(i), this@ArrayStep.scale.z.pow(i))
    }

    companion object {
        const val MAX_COUNT = 1000
    }
}

class ArrayCommand(
    originals: List<GameObject>,
    private val step: ArrayStep,
    private val scene: Scene,
    private val gameObjectManager: GameObjectManager,
    private val copy: (GameObject) -> GameObject,
) : Command {
    private class Placed(val gameObject: GameObject, val original: GameObject, val step: Int)

    private val originals = DropToSurfaceCommand.topLevel(originals).filter { it.getComponent<Transform>() != null }
    private var built: List<Placed>? = null
    private var selectionBefore: List<GameObject> = emptyList()

    val copies: List<GameObject> get() = built.orEmpty().map { it.gameObject }

    override fun execute() {
        selectionBefore = scene.selectedGameObjects
        val placed = built ?: build().also { built = it }
        placed.forEach {
            val parent = it.original.parent ?: scene
            val at = parent.children.indexOf(it.original)
            gameObjectManager.addGameObject(it.gameObject, parent, if (at >= 0) at + it.step else -1)
        }
        scene.setSelection(originals + placed.map { it.gameObject })
        scene.isDirty = true
    }

    override fun undo() {
        built.orEmpty().asReversed().forEach { gameObjectManager.removeGameObject(it.gameObject) }
        scene.setSelection(selectionBefore)
        scene.isDirty = true
    }

    private fun build(): List<Placed> {
        val count = step.count.coerceIn(0, ArrayStep.MAX_COUNT)
        val taken = HashMap<GameObject, MutableSet<String>>()
        return originals.flatMap { original ->
            val names = taken.getOrPut(original.parent ?: scene) {
                (original.parent ?: scene).children.mapTo(HashSet()) { it.name }
            }
            val transform = original.requireComponent<Transform>()
            (1..count).map { i ->
                val made = copy(original)
                made.name = CopyNames.next(original.name, names).also(names::add)
                made.getComponent<Transform>()?.copyFrom(step.transformOf(transform, i))
                Placed(made, original, i)
            }
        }
    }

    override fun getDisplayName(): String = "Array"
    override fun getTargetName(): String? = originals.singleOrNull()?.name ?: "${originals.size} objects"
}
