package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.extension
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.readText

/**
 * QA-26, GameEngine.md rule 14: (a) no Java sources, (b) no fully qualified `com.pafoid` names in code (import types
 * instead), (d) no `TODO` (open an issue). Covers every `src/main` of the build: the engine and the tools modules.
 * Comments and string literals are not code for (b): a KDoc link or a class name in a message may stay qualified.
 */
class KotlinCodeQualityGuardTest {

    private val root = Paths.get(System.getProperty("user.dir")).toAbsolutePath()
    private val mainRoots = listOf("src/main", "tools/cli/src/main", "tools/mcp/src/main").map(root::resolve).filter { it.isDirectory() }

    /** Text files a TODO can hide in; resources such as images and fonts are skipped. */
    private val textExtensions = setOf("kt", "kts", "java", "py", "js", "glsl", "vert", "frag", "txt", "md", "properties", "json")

    private fun mainFiles(): List<Path> = mainRoots.flatMap { r -> Files.walk(r).use { s -> s.filter { it.isRegularFile() }.toList() } }

    private fun rel(p: Path) = root.relativize(p).toString().replace('\\', '/')

    private fun javaSources(files: List<Path>) = files.filter { it.extension == "java" }.map(::rel)

    private val qualified = Regex("""\bcom\.pafoid\.""")
    private val todo = Regex("""\bTODO\b""")

    /** `line: text` of every fully qualified com.pafoid name in [text]'s code, outside package and import lines. */
    private fun qualifiedNames(text: String): List<String> {
        val code = scanKotlinSource(text).code.lines()
        val source = text.lines()
        return code.indices.filter { i ->
            val line = code[i].trimStart()
            !line.startsWith("package ") && !line.startsWith("import ") && qualified.containsMatchIn(line)
        }.map { "${it + 1}: ${source[it].trim()}" }
    }

    /** Lines of [text] with a TODO; anywhere in a Kotlin file but its string literals, anywhere in other text. */
    private fun todos(text: String, kotlin: Boolean): List<Int> {
        val lines = if (kotlin) scanKotlinSource(text).let { s -> s.code.lines().zip(s.comments.lines()) { a, b -> "$a $b" } } else text.lines()
        return lines.indices.filter { todo.containsMatchIn(lines[it]) }.map { it + 1 }
    }

    @Test
    fun KotlinOnly_NoJavaSourcesUnderSrcMain() {
        val java = javaSources(mainFiles())
        assertTrue(java.isEmpty(), "Rule 14a: Kotlin only, port these to Kotlin: $java")
    }

    @Test
    fun Imports_NoFullyQualifiedProjectNamesInCode() {
        val offenders = mainFiles().filter { it.extension == "kt" || it.extension == "kts" }.flatMap { f ->
            qualifiedNames(f.readText()).map { "${rel(f)}:$it" }
        }
        assertTrue(offenders.isEmpty(), "Rule 14b: import the type or function instead of naming it fully qualified:\n" + offenders.joinToString("\n"))
    }

    @Test
    fun NoTodo_NoTodoMarkersUnderSrcMain() {
        val offenders = mainFiles().filter { it.extension in textExtensions }.flatMap { f ->
            todos(f.readText(), kotlin = f.extension == "kt" || f.extension == "kts").map { "${rel(f)}:$it" }
        }
        assertTrue(offenders.isEmpty(), "Rule 14d: no TODO, open an issue (agents: report NEEDS) and remove the marker: $offenders")
    }

    @Test
    fun KotlinOnly_PlantedJavaFileIsReported() {
        val files = listOf(root.resolve("src/main/kotlin/A.kt"), root.resolve("src/main/java/com/x/Legacy.java"))
        assertEquals(listOf("src/main/java/com/x/Legacy.java"), javaSources(files))
    }

    @Test
    fun Imports_PlantedQualifiedNamesInCodeAreReported() {
        val text = """
            package com.pafoid.skate.engine
            import com.pafoid.skate.engine.ecs.Scene
            val a = getComponent<com.pafoid.skate.engine.ecs.components.FlickComponent>()
            val b = "${'$'}{com.pafoid.skate.editor.data.ViewportFocusReport()}"
        """.trimIndent()
        assertEquals(listOf(3, 4), qualifiedNames(text).map { it.substringBefore(':').toInt() })
    }

    @Test
    fun Imports_QualifiedNamesInCommentsAndStringsAreNotCode() {
        val text = """
            /** Resolved by [com.pafoid.skate.engine.ecs.Scene.findFirstByName]. /* nested com.pafoid.x */ still comment */
            // com.pafoid.skate.engine.ecs.Scene
            val imports = listOf("com.pafoid.skate.engine.scripting.api.*")
            val raw = ""${'"'}com.pafoid.skate.x ${'$'}{"com.pafoid.y"}""${'"'}
            val ch = '"'; val after = 1 // com.pafoid.z
        """.trimIndent()
        assertEquals(emptyList<String>(), qualifiedNames(text))
    }

    @Test
    fun NoTodo_PlantedTodosAreReported() {
        val kotlin = """
            // TODO: remove
            val x = 1 /* later: TODO */
            fun f(): Int = TODO()
            val label = "TODO list"
            val todoCount = 0
        """.trimIndent()
        assertEquals(listOf(1, 2, 3), todos(kotlin, kotlin = true))
        assertEquals(listOf(2), todos("# fine\n# TODO port\n", kotlin = false))
    }
}
