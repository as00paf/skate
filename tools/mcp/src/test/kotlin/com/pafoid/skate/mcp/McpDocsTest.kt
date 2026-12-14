package com.pafoid.skate.mcp

import com.pafoid.skate.editor.operations.EditorOperations
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class McpDocsTest {
    @Test
    fun Readme_ListsEveryToolOfTheServer() {
        val docs = McpDocs.markdown()
        (EditorOperations.all.map(::toolName) + SESSION_TOOLS).forEach { assertTrue("| `$it` |" in docs, "$it is not in the README") }
        assertTrue("\\|" in docs, "pipes in descriptions are escaped so tables keep their columns")
    }

    /** The README is generated: a stale copy is rewritten here, and the test fails so the new file gets committed. */
    @Test
    fun Readme_IsUpToDate() {
        val file = File(McpDocs.PATH)
        val generated = McpDocs.markdown()
        val current = if (file.isFile) file.readText().replace("\r\n", "\n") else null
        if (current != generated) file.writeText(generated)
        assertEquals(generated, current, "${McpDocs.PATH} was stale and has been regenerated: review and commit it")
    }
}
