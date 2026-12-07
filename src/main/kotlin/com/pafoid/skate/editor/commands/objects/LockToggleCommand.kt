package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.engine.ecs.GameObjectRef
import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.ecs.GameObject

class LockToggleCommand(
    gameObject: GameObject,
    private val newLockState: Boolean
) : Command {
    private val gameObjectRef = GameObjectRef(gameObject)
    /** ECS-34: found again by guid after a prefab instance rebuild. */
    private val gameObject: GameObject get() = gameObjectRef.get()
    private val oldLockState = gameObject.isLocked

    override fun execute() {
        gameObject.isLocked = newLockState
    }

    override fun undo() {
        gameObject.isLocked = oldLockState
    }

    override fun getDisplayName(): String = "Toggle Lock: ${gameObject.name}"
    override fun getTargetName(): String? = gameObject.name
}