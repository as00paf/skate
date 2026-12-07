package com.pafoid.skate.editor.commands.editor

import com.pafoid.skate.editor.commands.ExecuteOnlyCommand
import com.pafoid.skate.engine.ecs.systems.AnimationSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager

/** Shows or hides the IK debug lines (chains, targets, misses) in the viewport. */
class ToggleIkDebugCommand(private val systemManager: SystemManager) : ExecuteOnlyCommand {
    override fun execute() {
        systemManager.getSystem<AnimationSystem>()?.let { it.drawIkDebug = !it.drawIkDebug }
    }

    override fun undo() = execute()

    override fun getDisplayName(): String = "Toggle IK Debug"

    override fun getTargetName(): String = "window.game_viewport"
}
