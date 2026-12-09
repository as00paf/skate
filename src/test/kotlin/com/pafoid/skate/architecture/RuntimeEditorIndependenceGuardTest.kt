package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * ECS-48 (docs/design/TLG-12.md §6, slice 1): the runtime (`engine/` and `game/`, what the exported game and later the
 * Android player run) uses no editor class, neither by import nor by a fully qualified name in code. Comments and
 * strings may mention editor classes. The editor, the templates and `Main.kt` (the editor's entry point) are not runtime.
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

    /** Lines (1-based) whose code, outside comments and strings, names the editor package. */
    private fun editorReferences(text: String): List<Int> =
        scanKotlinSource(text).code.lines().withIndex().filter { EDITOR.containsMatchIn(it.value) }.map { it.index + 1 }

    private companion object {
        val RUNTIME_DIRS = listOf("engine", "game")
        val EDITOR = Regex("""\bcom\.pafoid\.skate\.editor\b(?!\w)""")
    }
}
