package com.pafoid.skate.editor.operations

import kotlinx.serialization.json.JsonObject

interface EditorUiHost {
    fun play(frames: Int, dt: Float)

    fun action(id: String, args: JsonObject)

    fun actions(): List<UiAction>
}

data class UiAction(
    val id: String,
    val label: String,
    val enabled: Boolean?,
    val shortcut: String? = null,
    val params: Map<String, String> = emptyMap(),
    val operation: String? = null,
    val labelKey: String = "",
    val icon: String = "",
    val keywords: List<String> = emptyList(),
)
