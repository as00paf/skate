package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.imgui.components.ModuleComponents
import com.pafoid.skate.engine.core.StringManager

object EnumLabels {
    fun key(value: Enum<*>): String = "enum.${value.declaringJavaClass.simpleName}.${value.name}"

    fun of(strings: StringManager, value: Enum<*>): String = key(value).let { if (strings.hasString(it)) strings.getString(it) else readable(value.name) }

    fun readable(name: String): String =
        if (name.any { it.isLowerCase() }) {
            ModuleComponents.humanize(name)
        } else {
            name.replace('_', ' ').lowercase().replaceFirstChar(Char::uppercaseChar)
        }

    fun all(strings: StringManager, values: List<Enum<*>>): Array<String> = values.map { of(strings, it) }.toTypedArray()
}
