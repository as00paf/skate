package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.scripting.completion.apiIndexFromReflection
import com.pafoid.skate.templates.AiKitReferences
import com.pafoid.skate.testing.orFail
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ScriptingApiDocTest {

    @Test
    fun EveryScriptApiMember_HasADocString() {
        val missing = apiIndexFromReflection().types.flatMap { t -> t.members.filter { it.doc.isNullOrBlank() }.map { "${t.name}.${it.name}" } }
        assertEquals(emptyList(), missing.sorted(), "add these to Docs in ApiIndex.kt")
    }

    @Test
    fun HandWrittenPart_NamesOnlyRealContextMembers() {
        val context = apiIndexFromReflection().type("ScriptContext").orFail().members.map { it.name }.toSet()
        val named = Regex("""\bctx\.([a-zA-Z]+)""").findAll(handWritten(read() ?: "")).map { it.groupValues[1] }.toSet()
        assertEquals(emptySet(), named - context, "docs/scripting-api.md names ctx members that do not exist")
    }

    @Test
    fun Reference_IsUpToDate() {
        val current = read()
        assertTrue(current != null && MARKER in current, "$PATH lost its '$MARKER' line")
        val generated = handWritten(current) + MARKER + "\n\n" + AiKitReferences.scriptApi() + "\n"
        if (current != generated) File(PATH).writeText(generated)
        assertEquals(generated, current, "$PATH was stale and has been regenerated: review and commit it")
    }

    private fun read(): String? = File(PATH).takeIf { it.isFile }?.readText()?.replace("\r\n", "\n")

    private fun handWritten(text: String) = text.substringBefore(MARKER)

    private companion object {
        const val PATH = "docs/scripting-api.md"
        const val MARKER =
            "<!-- Generated below by ScriptingApiDocTest from the script API (ApiIndex): do not edit. -->"
    }
}
