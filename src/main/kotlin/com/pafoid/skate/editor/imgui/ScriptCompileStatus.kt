package com.pafoid.skate.editor.imgui

/** Status bar label shown while Play or a scene precompile waits for scripts to compile. */
class ScriptCompileStatus(
    private val compiling: () -> Boolean,
    private val label: (String) -> String,
) {
    fun text(): String? = if (compiling()) label(KEY) else null

    companion object {
        const val KEY = "lbl.scripting.compiling"
    }
}
