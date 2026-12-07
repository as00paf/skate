package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.engine.ecs.GameObjectRef
import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.ecs.GameObject

class SetGameObjectEnabledCommand(
    gameObject: GameObject,
    private val enabled: Boolean,
) : Command {
    private val gameObjectRef = GameObjectRef(gameObject)
    /** ECS-34: found again by guid after a prefab instance rebuild. */
    private val gameObject: GameObject get() = gameObjectRef.get()
    private val previousValue = gameObject.isEnabled

    override fun execute() {
        gameObject.isEnabled = enabled
    }

    override fun undo() {
        gameObject.isEnabled = previousValue
    }

    override fun getDisplayName(): String = "Set Enabled"

    override fun getTargetName(): String = gameObject.name
}
