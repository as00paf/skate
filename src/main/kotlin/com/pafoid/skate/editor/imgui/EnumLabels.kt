package com.pafoid.skate.editor.imgui

import com.pafoid.skate.engine.core.StringManager

object EnumLabels {
    fun key(value: Enum<*>): String = "enum.${value.declaringJavaClass.simpleName}.${value.name}"

    fun of(strings: StringManager, value: Enum<*>): String = key(value).let { if (strings.hasString(it)) strings.getString(it) else value.name }

    fun all(strings: StringManager, values: List<Enum<*>>): Array<String> = values.map { of(strings, it) }.toTypedArray()
}
