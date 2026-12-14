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
 * GameEngine.md rule 14: no Java sources, no fully qualified `com.pafoid`, `kotlin` or `java` names in code, no `TODO`.
 * A KDoc link or a class name in a message may stay qualified. A name that clashes with another import (`kotlin.jvm.Transient`
 * next to `kotlinx.serialization.Transient`, `java.lang.Long` next to `kotlin.Long`) is imported with an alias.
 */
class KotlinCodeQualityGuardTest {

    private val root = Paths.get(System.getProperty("user.dir")).toAbsolutePath()
    private val mainRoots = listOf("src/main", "engine-runtime/src/main", "engine-desktop/src/main", "tools/cli/src/main", "tools/mcp/src/main").map(root::resolve).filter { it.isDirectory() }

    private val textExtensions = setOf("kt", "kts", "java", "py", "js", "glsl", "vert", "frag", "txt", "md", "properties", "json")

    private fun mainFiles(): List<Path> = mainRoots.flatMap { r -> Files.walk(r).use { s -> s.filter { it.isRegularFile() }.toList() } }

    private fun rel(p: Path) = root.relativize(p).toString().replace('\\', '/')

    private fun javaSources(files: List<Path>) = files.filter { it.extension == "java" }.map(::rel)

    // `kotlin.` or `java.` followed by a class or a further package segment, so a variable named `kotlin` is not a package.
    private val qualified = Regex("""(?<![\w.`])(?:com\.pafoid\.|(?:kotlin|java)\.(?:[A-Z]|[a-z_]\w*\.\w))""")
    private val todo = Regex("""\bTODO\b""")

    private fun qualifiedNames(text: String): List<String> {
        val code = scanKotlinSource(text).code.lines()
        val source = text.lines()
        return code.indices.filter { i ->
            val line = code[i].trimStart()
            !line.startsWith("package ") && !line.startsWith("import ") && qualified.containsMatchIn(line)
        }.map { "${it + 1}: ${source[it].trim()}" }
    }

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
    fun Imports_PlantedQualifiedKotlinAndJavaNamesAreReported() {
        val text = """
            import java.io.File
            import kotlin.jvm.Transient as JvmTransient
            val a = kotlin.math.abs(-1f)
            val b = java.util.concurrent.ConcurrentHashMap<String, Int>()
            @kotlin.jvm.Transient var c = 0
            val d: kotlin.Unit = Unit
            val e = java.lang.System.nanoTime()
            val f = Foo::class.java.name
            val g = kotlin.isEmpty()
            val h = File(System.getProperty("java.io.tmpdir"))
        """.trimIndent()
        assertEquals(listOf(3, 4, 5, 6, 7), qualifiedNames(text).map { it.substringBefore(':').toInt() })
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
