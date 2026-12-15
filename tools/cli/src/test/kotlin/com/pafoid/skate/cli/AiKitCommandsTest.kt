package com.pafoid.skate.cli

import com.pafoid.skate.templates.AiKit
import com.pafoid.skate.templates.EmptyTemplate
import kotlin.test.Test
import kotlin.test.assertTrue

/** The project AI kit names only `skate` commands this CLI has. */
class AiKitCommandsTest {
    @Test
    fun AiKit_NamesOnlyExistingCliCommands() {
        val commands = Regex("^ {2}([a-z]+)\\b", RegexOption.MULTILINE).findAll(CliArguments.usage).map { it.groupValues[1] }.toSet()
        assertTrue("validate" in commands && "op" in commands, "commands parsed from the usage: $commands")
        val used = Regex("\\bskate ([a-z]+)\\b")
        val unknown = AiKit.render("Demo", EmptyTemplate.ID).flatMap { (path, text) ->
            used.findAll(text).map { it.groupValues[1] }.filter { it !in commands }.map { "$path: skate ${it}" }.toList()
        }.distinct()
        assertTrue(unknown.isEmpty(), unknown.joinToString("\n"))
    }
}
