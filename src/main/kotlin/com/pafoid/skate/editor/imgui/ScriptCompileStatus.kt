package com.pafoid.skate.editor.imgui

class ScriptCompileStatus(
    private val compiling: () -> Boolean,
    private val label: (String) -> String,
) {
    fun text(): String? = if (compiling()) label(KEY) else null
}

private const val KEY = "lbl.scripting.compiling"
