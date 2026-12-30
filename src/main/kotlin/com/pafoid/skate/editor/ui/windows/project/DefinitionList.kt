package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.operations.OpFailure
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui

internal fun <T : Any> loadedOrProblem(load: () -> T): T? = try {
    load()
} catch (e: OpFailure) {
    MImGui.wrappedText(e.message.orEmpty())
    null
}

internal fun StringManager.button(key: String): Boolean = tipped(ImGui.button(label(key)), key)

internal fun <T> List<T>.replaced(index: Int, value: T?): List<T> =
    toMutableList().also { if (value == null) it.removeAt(index) else it[index] = value }

internal fun <T> List<T>.moved(from: Int, to: Int): List<T> =
    if (to in indices) toMutableList().also { it.add(to, it.removeAt(from)) } else this

internal fun <T> StringManager.moveButtons(area: String, all: List<T>, index: Int, define: (List<T>) -> Unit) {
    if (button("$area.move_up") && index > 0) define(all.moved(index, index - 1))
    ImGui.sameLine()
    if (button("$area.move_down") && index < all.lastIndex) define(all.moved(index, index + 1))
    ImGui.sameLine()
}
