package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.engine.ecs.GameObjectRef
import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.ecs.GameObject

class VisibilityToggleCommand(
    gameObject: GameObject,
    private val newVisibility: Boolean
) : Command {
    private val gameObjectRef = GameObjectRef(gameObject)
    /** ECS-34: found again by guid after a prefab instance rebuild. */
    private val gameObject: GameObject get() = gameObjectRef.get()
    private val oldVisibility = gameObject.isVisible

    override fun execute() {
        gameObject.isVisible = newVisibility
    }

    override fun undo() {
        gameObject.isVisible = oldVisibility
    }

    override fun getDisplayName(): String = "Toggle Visibility: ${gameObject.name}"
    override fun getTargetName(): String? = gameObject.name
}