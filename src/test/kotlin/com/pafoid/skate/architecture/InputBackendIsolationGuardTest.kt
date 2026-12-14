package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.isRegularFile
import kotlin.io.path.readText

/**
 * Input reaches the platform only through `InputBackend`: LWJGL appears only in the desktop backend
 * (`engine/input/glfw/`), so an Android backend can replace it. No code names that backend: the desktop registers it
 * as the `InputBackend` service, because no runtime file may reference a desktop one.
 */
private const val INPUT = "engine/input/"
private const val GLFW_BACKEND = "engine/input/glfw/"
private val INPUT_FILES = setOf(
    "engine/ecs/systems/InputSystem.kt",
    "engine/ecs/systems/InputSampleSystem.kt",
    "engine/ecs/components/InputStateComponent.kt",
    "engine/events/InputEvents.kt",
)

class InputBackendIsolationGuardTest {

    private val root: Path = Paths.get(System.getProperty("user.dir")).toAbsolutePath().resolve("src/main/kotlin/com/pafoid/skate")

    private fun files(): List<Pair<String, String>> = Files.walk(root).use { paths ->
        paths.filter { it.isRegularFile() && it.fileName.toString().endsWith(".kt") }
            .map { root.relativize(it).invariantSeparatorsPathString to it.readText() }
            .toList()
    }

    private fun code(text: String) = text.lines()
        .filterNot { it.trimStart().let { l -> l.startsWith("*") || l.startsWith("/*") } }
        .map { it.substringBefore("//") }

    @Test
    fun InputCode_UsesLwjglOnlyInTheGlfwBackend() {
        val leaking = files()
            .filter { (path, _) -> (path.startsWith(INPUT) || path in INPUT_FILES) && !path.startsWith(GLFW_BACKEND) }
            .filter { (_, text) -> code(text).any { it.contains("org.lwjgl") } }
            .map { it.first }
        assertTrue(leaking.isEmpty(), "Input code must reach the platform through InputBackend: $leaking")
    }

    @Test
    fun GlfwBackend_IsNamedByNoOtherFile() {
        val users = files()
            .filter { (path, _) -> !path.startsWith(GLFW_BACKEND) }
            .filter { (_, text) -> code(text).any { it.contains("GlfwInputBackend") } }
            .map { it.first }
            .toSet()
        assertEquals(emptySet<String>(), users, "use InputBackends.create(), not the GLFW backend")
    }
}
