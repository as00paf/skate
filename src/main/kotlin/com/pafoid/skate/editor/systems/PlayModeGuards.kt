package com.pafoid.skate.editor.systems

import com.pafoid.skate.engine.input.ActionBinding

object PlayModeGuards {

    fun deselectClaimedByGame(playing: Boolean, deselectKey: Int, gameBindings: List<ActionBinding>): Boolean =
        playing && gameBindings.any { it is ActionBinding.Key && it.key == deselectKey }

    fun canSaveScene(playing: Boolean): Boolean = !playing
}
