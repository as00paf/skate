package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import java.net.URLClassLoader
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.concurrent.Executor
import kotlin.io.path.createDirectories
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.isRegularFile
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotSame
import kotlin.test.assertTrue

/** A host only a test service file lists; ServiceLoader needs a public class with a no-argument constructor. */
class DiscoveredFakeHost : ScriptHost {
    override val language = ScriptLanguage.LUA
    override val fileExtensions = setOf("fakediscovered")
    override fun load(source: ScriptSource): ScriptLoadResult = ScriptLoadResult.Failure(emptyList())
}

class ScriptHostDiscoveryTest {

    @Test
    fun RegisterDiscovered_FindsTheDesktopTypeScriptHost() {
        val registry = ScriptHostRegistry()

        val found = registry.registerDiscovered()

        assertTrue(found.any { it is TypeScriptHost }, "META-INF/services lists TypeScriptHost: $found")
        assertIs<TypeScriptHost>(registry.hostFor("player.ts"))
        assertIs<TypeScriptHost>(registry.hostFor("player.js"))
    }

    @Test
    fun RegisterDiscovered_GivesEachRegistryItsOwnHosts() {
        val first = ScriptHostRegistry().also { it.registerDiscovered() }
        val second = ScriptHostRegistry().also { it.registerDiscovered() }

        assertNotSame(first.hostFor("a.ts"), second.hostFor("a.ts"), "closeAll on one registry must not close another's")
    }

    @Test
    fun RegisterDiscovered_SkipsAndReportsABrokenEntry_KeepsTheOthers() {
        val dir = Files.createTempDirectory("script-hosts")
        dir.resolve("META-INF/services").createDirectories()
            .resolve(ScriptHost::class.java.name)
            .writeText("com.example.MissingScriptHost\n${DiscoveredFakeHost::class.java.name}\n")
        val errors = mutableListOf<Throwable>()

        URLClassLoader(arrayOf(dir.toUri().toURL()), javaClass.classLoader).use { loader ->
            val registry = ScriptHostRegistry()
            registry.registerDiscovered(loader) { errors += it }

            assertIs<DiscoveredFakeHost>(registry.hostFor("a.fakediscovered"))
            assertIs<TypeScriptHost>(registry.hostFor("a.ts"), "the classpath's own service file still counts")
        }
        assertEquals(1, errors.size, "only the missing class fails: $errors")
        assertTrue(errors.single().message.orEmpty().contains("MissingScriptHost"), "${errors.single()}")
    }

    @Test
    fun ScriptingSystem_DefaultHostsRunATypeScriptScript() {
        val source = """
            export function onUpdate(ctx: any, dt: number): void {
                ctx.entity.transform.position.x = 3;
            }
        """.trimIndent()
        val transform = Transform()
        val scene = Scene("ts")
        scene.addChild(GameObject("mover").addComponent(transform).addComponent(ScriptComponent("mover.ts")))
        val logger = LoggerService()
        val scripting = ScriptingSystem(
            logger,
            compileExecutor = Executor(Runnable::run),
            readBytes = { if (it == "mover.ts") source.toByteArray() else null },
        )
        scripting.init(scene)
        scene.isRunning = true

        try {
            repeat(3) { scripting.update(1f / 60f) }
        } finally {
            scripting.destroy()
        }

        assertEquals(3f, transform.translation.x, 1e-4f, "logs: ${logger.logs.map { it.message }}")
    }

    @Test
    fun RuntimeSources_DoNotReferenceTypeScriptHost() {
        val root: Path = Paths.get(System.getProperty("user.dir")).resolve("src/main/kotlin/com/pafoid/skate")
        val reference = Regex("""import\s+[\w.]*\.TypeScriptHost\b|\bTypeScriptHost\s*(\(|::)""")
        val offenders = listOf("engine", "game").flatMap { dir ->
            Files.walk(root.resolve(dir)).use { paths ->
                paths.filter { it.isRegularFile() && it.fileName.toString().endsWith(".kt") }
                    .filter { it.fileName.toString() != "TypeScriptHost.kt" && reference.containsMatchIn(it.readText()) }
                    .map { root.relativize(it).invariantSeparatorsPathString }
                    .toList()
            }
        }

        assertEquals(emptyList(), offenders, "get script hosts from ScriptHostRegistry.registerDiscovered (TLG-61 §1.2)")
    }
}
