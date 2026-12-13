package com.pafoid.skate.editor.systems

import com.pafoid.skate.engine.input.ActionBinding

object PlayModeGuards {

    /**
     * True when the editor's deselect key must be ignored: in Play, a key that the game's UI cancel or pause action
     * also uses (Esc by default, bound to both) belongs to the game, where it backs out of a dialog or opens the
     * pause menu.
     */
    fun deselectClaimedByGame(playing: Boolean, deselectKey: Int, gameBindings: List<ActionBinding>): Boolean =
        playing && gameBindings.any { it is ActionBinding.Key && it.key == deselectKey }

    /**
     * Scene saves are refused in Play: the live scene holds runtime state and runtime-only objects (the pause menu),
     * which must not end up in the scene file.
     */
    fun canSaveScene(playing: Boolean): Boolean = !playing
}
