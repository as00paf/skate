package com.pafoid.skate.editor.imgui

import imgui.type.ImString

internal fun textBuffer(text: String = ""): ImString = ImString(0).apply {
    inputData.isResizable = true
    set(text)
}
