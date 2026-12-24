package com.pafoid.skate.editor.imgui

import com.pafoid.skate.engine.core.StringManager

object ImGuiIds {
    const val STABLE = "###"

    fun stable(text: String, id: String): String = "$text$STABLE$id"

    fun hashedPart(label: String): String {
        val i = label.lastIndexOf(STABLE)
        return if (i >= 0) label.substring(i) else label
    }
}

fun StringManager.label(key: String, prefix: String = ""): String = ImGuiIds.stable(prefix + getString(key), key)
