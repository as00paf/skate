package com.pafoid.skate.editor.scripting.code

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class CodeChangeDebounceTest {

    private val a = mapOf("Game.kt" to (1L to 10L))
    private val b = mapOf("Game.kt" to (2L to 11L))
    private val c = mapOf("Game.kt" to (3L to 12L))

    @Test
    fun FirstObservation_IsTheBaseline() {
        val debounce = CodeChangeDebounce(300)
        assertFalse(debounce.observe(a, 0))
        assertFalse(debounce.observe(a, 10_000))
    }

    @Test
    fun Change_IsDueOnceAfterThreeHundredQuietMillis() {
        val debounce = CodeChangeDebounce(300)
        debounce.observe(a, 0)

        assertFalse(debounce.observe(b, 1000))
        assertFalse(debounce.observe(b, 1299))
        assertTrue(debounce.observe(b, 1300))
        assertFalse(debounce.observe(b, 2000))
    }

    @Test
    fun ChangesInARow_RestartTheWait() {
        val debounce = CodeChangeDebounce(300)
        debounce.observe(a, 0)
        debounce.observe(b, 1000)

        assertFalse(debounce.observe(c, 1200))
        assertFalse(debounce.observe(c, 1400))
        assertTrue(debounce.observe(c, 1500))
    }

    @Test
    fun Fingerprint_ListsCodeAndScriptFilesWithRelativePaths(@TempDir dir: File) {
        File(dir, "sub").mkdirs()
        File(dir, "Game.kt").writeText("x")
        File(dir, "sub/Spin.kt").writeText("yy")
        listOf("rules.kts", "rules.lua", "ui.ts", "ui.js", "Upper.LUA").forEach { File(dir, it).writeText("s") }
        File(dir, "notes.txt").writeText("z")

        val fingerprint = CodeFingerprint.of(dir)

        assertEquals(
            setOf("Game.kt", "sub/Spin.kt", "rules.kts", "rules.lua", "ui.ts", "ui.js", "Upper.LUA"),
            fingerprint.keys,
        )
        assertEquals(2L, fingerprint.getValue("sub/Spin.kt").second)
        assertEquals(emptyMap<String, Pair<Long, Long>>(), CodeFingerprint.of(File(dir, "missing")))
    }

    @Test
    fun Watcher_CallsBackAfterAQuietPoll(@TempDir dir: File) {
        var calls = 0
        // Driven by hand: start() would also poll on its own thread.
        val watcher = CodeWatcher(dir, { calls++ }, debounce = CodeChangeDebounce(0))
        watcher.poll() // baseline
        File(dir, "Game.kt").writeText("x")
        watcher.poll() // sees the change
        watcher.poll() // quiet: due
        watcher.poll()
        assertEquals(1, calls)
    }
}
