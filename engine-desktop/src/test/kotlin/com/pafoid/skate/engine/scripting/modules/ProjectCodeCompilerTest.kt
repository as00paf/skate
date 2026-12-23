package com.pafoid.skate.engine.scripting.modules

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.ComponentRegistry
import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.testing.orFail
import kotlinx.serialization.KSerializer
import kotlinx.serialization.serializer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.net.URLClassLoader
import kotlin.reflect.KClass

private const val COMPONENT_SOURCE = """package game

import com.pafoid.skate.engine.ecs.components.Component
import kotlinx.serialization.Serializable

@Serializable
class Spinner(var degreesPerSecond: Float = 90f) : Component()
"""

private const val ENTRY_SOURCE = """package game.rules

import com.pafoid.skate.engine.scripting.api.Script
import game.Spinner

object MyGame : Script {
    fun sample() = Spinner(45f)
}
"""

/** [Script] stands in for `GameModule`, which does not exist yet; discovery is the same for any interface. */
class ProjectCodeCompilerTest {

    @TempDir
    lateinit var project: File

    private val compiler = ProjectCodeCompiler(entryType = Script::class.java.name)

    private fun write(path: String, text: String) = File(project, path).apply { parentFile.mkdirs(); writeText(text) }

    private fun compileSuccess(): CodeCompileResult.Success {
        val result = compiler.compile(project)
        assertTrue(result is CodeCompileResult.Success, "compiled: $result")
        return result as CodeCompileResult.Success
    }

    private fun compileFailure(): CodeCompileResult.Failure {
        val result = compiler.compile(project)
        assertTrue(result is CodeCompileResult.Failure, "failed: $result")
        return result as CodeCompileResult.Failure
    }

    @Test
    fun Compile_TwoFileModuleWithSerializableComponent_WritesACachedJarWhoseComponentRoundTrips() {
        write("Code/Spinner.kt", COMPONENT_SOURCE)
        write("Code/rules/MyGame.kt", ENTRY_SOURCE)

        val result = compileSuccess()
        println("ProjectCodeCompiler timing: first compile in this test ${result.millis} ms")

        assertFalse(result.cached)
        assertEquals("game.rules.MyGame", result.entry)
        assertEquals(File(project, "$CODE_CACHE_DIR/${result.key}.jar"), result.jar)
        URLClassLoader(arrayOf(result.jar.toURI().toURL()), javaClass.classLoader).use { loader ->
            @Suppress("UNCHECKED_CAST")
            val type = loader.loadClass("game.Spinner").kotlin as KClass<Component>
            roundTrip(type)
        }
    }

    private fun roundTrip(type: KClass<Component>) {
        @Suppress("UNCHECKED_CAST")
        val serializer = serializer(type.java) as KSerializer<Component>
        ComponentRegistry.register(type, serializer) { type.java.getDeclaredConstructor().newInstance() }
        try {
            val spinner = type.java.getConstructor(Float::class.javaPrimitiveType).newInstance(30f)
            val json = Serializer().encode(listOf(GameObject("Wheel").addComponent(spinner)))
            val loaded = Serializer().decode<List<GameObject>>(json).single().components.single { type.isInstance(it) }

            assertEquals(30f, type.java.getMethod("getDegreesPerSecond").invoke(loaded), "saved field read back: $json")
        } finally {
            ComponentRegistry.unregister(type)
        }
    }

    @Test
    fun Compile_Unchanged_ReadsTheCachedJarAndChanged_RecompilesAndDropsTheOldJar() {
        write("Code/Spinner.kt", COMPONENT_SOURCE)
        write("Code/rules/MyGame.kt", ENTRY_SOURCE)
        val first = compileSuccess()

        val again = compileSuccess()
        assertTrue(again.cached, "unchanged sources load from the cache")
        assertEquals(first.key, again.key)
        assertEquals(1, compiler.compilations)
        println("ProjectCodeCompiler timing: cache hit ${again.millis} ms")

        write("Code/Spinner.kt", COMPONENT_SOURCE.replace("90f", "120f"))
        val changed = compileSuccess()
        println("ProjectCodeCompiler timing: warm recompile ${changed.millis} ms")

        assertFalse(changed.cached)
        assertTrue(changed.key != first.key)
        assertEquals(
            listOf(changed.jar.name), File(project, CODE_CACHE_DIR).list().orFail().filter { it.endsWith(".jar") },
        )
    }

    @Test
    fun Compile_TypeError_ReportsProjectPathLineAndColumnAndKeepsNoJar() {
        write("Code/rules/MyGame.kt", ENTRY_SOURCE.replace("import game.Spinner\n", "").replace("fun sample() = Spinner(45f)", "val count: Int = \"many\""))

        val error = compileFailure().errors.single()

        assertEquals("Code/rules/MyGame.kt", error.path)
        assertEquals(6, error.line)
        assertTrue((error.column ?: 0) > 0, "column: $error")
        assertTrue(File(project, CODE_CACHE_DIR).list().orEmpty().none { it.endsWith(".jar") })
    }

    @Test
    fun Compile_EditorClass_DoesNotResolve() {
        write("Code/rules/MyGame.kt", ENTRY_SOURCE.replace("import game.Spinner", "import com.pafoid.skate.editor.operations.Operation").replace("fun sample() = Spinner(45f)", "val op: Operation<*>? = null"))

        val errors = compileFailure().errors

        assertTrue(errors.any { it.path == "Code/rules/MyGame.kt" && it.line == 4 && "editor" in it.message }, "errors: $errors")
    }

    @Test
    fun Compile_NoEntryClass_FailsNamingTheInterface() {
        write("Code/Spinner.kt", COMPONENT_SOURCE)

        val error = compileFailure().errors.single()

        assertEquals(CODE_DIR, error.path)
        assertTrue("implements Script" in error.message, error.message)
    }

    @Test
    fun Compile_NoCodeFolder_IsNoCode() {
        assertEquals(CodeCompileResult.NoCode, compiler.compile(project))
    }

    @Test
    fun Compile_WithoutTheSerializationPlugin_FailsWithoutThrowing() {
        write("Code/Spinner.kt", COMPONENT_SOURCE)

        val result = ProjectCodeCompiler(serializationPlugin = { null }).compile(project)

        assertTrue(result is CodeCompileResult.Failure && "serialization" in result.errors.single().message, "result: $result")
    }

    @Test
    fun Classpath_HasTheEngineButNoEditorOrBackend() {
        val entries = ModuleClasspath.discover()

        assertTrue(entries.isNotEmpty())
        assertTrue(entries.none { File(it, "com/pafoid/skate/editor").exists() }, "no editor classes: $entries")
        assertTrue(entries.none { "lwjgl" in it.name || "bullet" in it.name || "imgui" in it.name }, "no backends: $entries")
        assertTrue(ModuleClasspath.serializationPlugin()?.isFile == true, "the test runtime carries the plugin")
    }
}
