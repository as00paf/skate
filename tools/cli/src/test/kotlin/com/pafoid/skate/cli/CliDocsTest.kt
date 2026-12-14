package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.EditorOperations
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CliDocsTest {
    @Test
    fun Reference_ListsEveryOperationAndOption() {
        val docs = CliDocs.markdown()
        EditorOperations.all.forEach { op ->
            assertTrue("#### `${op.id}`" in docs, "${op.id} is not documented")
            op.params.forEach { assertTrue("| `--${it.name}` |" in docs, "${op.id} --${it.name}") }
        }
        assertTrue(CliArguments.usage in docs, "the commands section is the usage text")
    }

    /** docs/cli.md is generated: a stale copy is rewritten here, and the test fails so the new file gets committed. */
    @Test
    fun Reference_IsUpToDate() {
        val file = File(CliDocs.PATH)
        val generated = CliDocs.markdown()
        val current = if (file.isFile) file.readText().replace("\r\n", "\n") else null
        if (current != generated) file.writeText(generated)
        assertEquals(generated, current, "${CliDocs.PATH} was stale and has been regenerated: review and commit it")
    }
}
