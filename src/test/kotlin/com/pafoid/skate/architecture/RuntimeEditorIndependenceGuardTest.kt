package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * The runtime (`engine/` and `game/`, what exported games run) uses no editor class, by import or by a fully qualified
 * name in code. Comments and strings may mention editor classes.
 */
class RuntimeEditorIndependenceGuardTest {
    private val root = File("src/main/kotlin/com/pafoid/skate")

    @Test
    fun RuntimeSources_ReferenceNoEditorPackage() {
        val runtime = RUNTIME_DIRS.map { File(root, it) }
        runtime.forEach { assertTrue(it.isDirectory, "missing runtime source folder $it") }
        val files = runtime.flatMap { dir -> dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }
        assertTrue(files.size > 100, "expected the runtime sources, found ${files.size} files")
        val offenders = files.flatMap { file -> editorReferences(file.readText()).map { "${file.invariantSeparatorsPath}:$it" } }
        assertTrue(offenders.isEmpty(), "runtime code must not use com.pafoid.skate.editor (TLG-12 §6):\n" + offenders.joinToString("\n"))
    }

    @Test
    fun EditorReferences_FindsImportsAndQualifiedNames_NotCommentsOrStrings() {
        val source = """
            package com.pafoid.skate.engine.x

            import com.pafoid.skate.editor.project.Wizard
            // com.pafoid.skate.editor.project.InAComment
            /** [com.pafoid.skate.editor.data.InKDoc] */
            val label = "com.pafoid.skate.editor.InAString"
            val icon = com.pafoid.skate.editor.imgui.data.Icons.CUBE
            import com.pafoid.skate.editorial.NotTheEditor
        """.trimIndent()
        assertEquals(listOf(3, 7), editorReferences(source))
    }

    private fun editorReferences(text: String): List<Int> =
        scanKotlinSource(text).code.lines().withIndex().filter { EDITOR.containsMatchIn(it.value) }.map { it.index + 1 }

    private companion object {
        val RUNTIME_DIRS = listOf("engine", "game")
        val EDITOR = Regex("""\bcom\.pafoid\.skate\.editor\b(?!\w)""")
    }
}
