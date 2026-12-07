package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.engine.ecs.GameObjectRef
import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.ecs.GameObject

class RenameGameObjectCommand(
    gameObject: GameObject,
    private val newName: String,
    private val oldName: String
) : Command {
    private val gameObjectRef = GameObjectRef(gameObject)
    /** ECS-34: found again by guid after a prefab instance rebuild. */
    private val gameObject: GameObject get() = gameObjectRef.get()
    override fun execute() {
        gameObject.name = newName
    }

    override fun undo() {
        gameObject.name = oldName
    }

    override fun getDisplayName(): String = "Rename ${gameObject.name}"
    override fun getTargetName(): String? = gameObject.name
}
