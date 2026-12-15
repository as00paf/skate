package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.scripting.completion.apiIndexFromReflection
import com.pafoid.skate.templates.AiKitReferences
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The script API reference: every member carries a doc string, and docs/scripting-api.md ends with the reference the
 * AI kit's `{{scriptApi}}` renders from the same index.
 */
class ScriptingApiDocTest {

    @Test
    fun EveryScriptApiMember_HasADocString() {
        val missing = apiIndexFromReflection().types.flatMap { t -> t.members.filter { it.doc.isNullOrBlank() }.map { "${t.name}.${it.name}" } }
        assertEquals(emptyList(), missing.sorted(), "add these to Docs in ApiIndex.kt")
    }

    /** The hand-written part names only `ctx` members that exist. */
    @Test
    fun HandWrittenPart_NamesOnlyRealContextMembers() {
        val context = apiIndexFromReflection().type("ScriptContext")!!.members.map { it.name }.toSet()
        val named = Regex("""\bctx\.([a-zA-Z]+)""").findAll(handWritten(read() ?: "")).map { it.groupValues[1] }.toSet()
        assertEquals(emptySet(), named - context, "docs/scripting-api.md names ctx members that do not exist")
    }

    /** The reference is generated: a stale copy is rewritten here, and the test fails so the new file gets committed. */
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
        /** Everything below this line is generated. */
        const val MARKER = "<!-- Generated below by ScriptingApiDocTest from the script API (ApiIndex): do not edit. -->"
    }
}
