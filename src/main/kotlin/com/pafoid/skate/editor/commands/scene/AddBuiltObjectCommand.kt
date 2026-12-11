package com.pafoid.skate.editor.commands.scene

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.GameObjectManager

/** Adds an object that [build] creates once, on the first execute. */
abstract class AddBuiltObjectCommand(
    protected val scene: Scene,
    private val gameObjectManager: GameObjectManager,
) : Command {
    private var built: GameObject? = null

    val gameObject: GameObject? get() = built

    protected abstract fun build(): GameObject

    protected open fun parent(): GameObject = scene

    override fun execute() {
        val obj = built ?: build().also { built = it }
        gameObjectManager.addGameObject(obj, parent())
        scene.selectedGameObject = obj
        scene.isDirty = true
    }

    override fun undo() {
        val obj = built ?: return
        gameObjectManager.removeGameObject(obj)
        scene.removeFromSelection(obj)
        scene.isDirty = true
    }
}
