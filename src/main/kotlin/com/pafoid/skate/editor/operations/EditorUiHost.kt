package com.pafoid.skate.editor.operations

/** What the running editor window gives the editor operations: its own Play and its menus. */
interface EditorUiHost {
    /** Plays the current scene for [frames] steps of [dt] seconds and stops; [OpFailure] when Play cannot start. */
    fun play(frames: Int, dt: Float)

    /** Clicks the menu item [path] (`menu/item`); fails with [OpFailure] naming the known items when there is none. */
    fun menu(path: String)
}
