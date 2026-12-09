package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.readText

/**
 * GPL-40b (docs/design/GPL-40.md §3.1, decision §11.2): only `InputSampleSystem` writes the per-frame fields of
 * `InputStateComponent`; every other main-source file only reads them. Textual check over `src/main`: an assignment to
 * a runtime field through a dot (`state.jumpHeld = ...`, `state.moveDirection.set(...)`), a write to the sampled
 * actions, or a `reset()` of an input state. Named arguments (`jumpHeld = input.jumpHeld`) have no dot and pass.
 */
class InputStateWriterGuardTest {

    private val root: Path = Paths.get(System.getProperty("user.dir")).resolve("src/main/kotlin/com/pafoid/skate")
    private val writer = "engine/ecs/systems/InputSampleSystem.kt"
    private val component = "engine/ecs/components/InputStateComponent.kt"

    private val scalarFields = listOf("sprintPressed", "crouchPressed", "jumpPressed", "jumpHeld", "mountPressed", "worldMove")
    private val vectorFields = listOf("moveDirection", "cameraLook")

    private val patterns: List<Regex> = listOf(
        Regex("""\.(${scalarFields.joinToString("|")})\s*(=(?!=)|\|=|&=)"""),
        Regex("""\.(${vectorFields.joinToString("|")})\s*(\.(set|add|sub|mul|zero|normalize|negate)\s*\(|\.(x|y)\s*([-+*/]?=)(?!=))"""),
        Regex("""\.sampled\b"""),
        Regex("""(?i)input\w*\s*\??\.reset\(\)"""),
    )

    private fun rel(p: Path) = root.relativize(p).invariantSeparatorsPathString

    @Test
    fun InputStateComponent_IsWrittenOnlyByInputSampleSystem() {
        assertTrue(Files.exists(root.resolve(writer)), "The input writer moved; update the guard: $writer")
        val files = Files.walk(root).use { s -> s.filter { it.toString().endsWith(".kt") }.toList() }
            .filter { rel(it) != writer && rel(it) != component }
            .filter { it.readText().contains("InputStateComponent") }
        val violations = files.flatMap { f ->
            f.readText().lines().mapIndexedNotNull { i, line ->
                val code = line.substringBefore("//")
                if (patterns.any { it.containsMatchIn(code) }) "${rel(f)}:${i + 1}: ${line.trim()}" else null
            }
        }
        assertTrue(violations.isEmpty(), "Only InputSampleSystem writes InputStateComponent (GPL-40 §3.1):\n" + violations.joinToString("\n"))
    }

    @Test
    fun Guard_CatchesTheWritesItIsMeantFor() {
        val bad = listOf(
            "state.jumpHeld = true",
            "state.worldMove = true",
            "input.moveDirection.set(1f, 0f)",
            "state.cameraLook.x += dx",
            "state.sampled[id] = v",
            "inputState.reset()",
        )
        val good = listOf(
            "jumpHeld = input.jumpHeld,",
            "if (state.jumpHeld == true) jump()",
            "val look = Vector2f(state.cameraLook)",
            "state.action(\"fire\").down",
        )
        bad.forEach { line -> assertTrue(patterns.any { it.containsMatchIn(line) }, "not caught: $line") }
        good.forEach { line -> assertTrue(patterns.none { it.containsMatchIn(line) }, "false positive: $line") }
    }
}
