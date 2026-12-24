package com.pafoid.skate.editor.commands

interface KeyedCommand {
    val displayNameKey: String
    val displayNameArgs: List<Any> get() = emptyList()
}
