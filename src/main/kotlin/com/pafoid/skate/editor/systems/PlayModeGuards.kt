package com.pafoid.skate.editor.systems

import com.pafoid.skate.engine.input.ActionBinding

object PlayModeGuards {

    /**
     * True when the editor's deselect key must be ignored: in Play, a key that the game's UI cancel action also uses
     * (Esc by default) belongs to the game, where it opens the pause menu.
     */
    fun deselectClaimedByGame(playing: Boolean, deselectKey: Int, cancelBindings: List<ActionBinding>): Boolean =
        playing && cancelBindings.any { it is ActionBinding.Key && it.key == deselectKey }

    /**
     * Scene saves are refused in Play: the live scene holds runtime state and runtime-only objects (the pause menu),
     * which must not end up in the scene file.
     */
    fun canSaveScene(playing: Boolean): Boolean = !playing
}
