package com.pafoid.skate.editor.shell

import com.pafoid.skate.editor.imgui.EditorWindow
import com.pafoid.skate.editor.imgui.WindowCategory
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ShellHistoryTest {

    @Test
    fun `collapses consecutive duplicates, ignores blanks and keeps the newest entries`() {
        val h = ShellHistory(capacity = 3)
        listOf("a", "a", " ", "b", "c", "d").forEach { h.add(it) }
        assertEquals(listOf("b", "c", "d"), h.items)
    }

    @Test
    fun `up and down recall like a terminal`() {
        val h = ShellHistory()
        listOf("one", "two", "three").forEach { h.add(it) }
        assertEquals("three", h.previous())
        assertEquals("two", h.previous())
        assertEquals("one", h.previous())
        assertNull(h.previous())
        assertEquals("two", h.next())
        assertEquals("three", h.next())
        assertEquals("", h.next())
        assertNull(h.next())
        h.add("four")
        assertEquals("four", h.previous())
    }

    @Test
    fun `persists across sessions`(@TempDir dir: File) {
        val file = File(dir, "shell_history.txt")
        ShellHistory(file).load().apply { add("gradlew.bat test"); add("echo é") }
        val reloaded = ShellHistory(file).load()
        assertEquals(listOf("gradlew.bat test", "echo é"), reloaded.items)
        assertEquals("echo é", reloaded.previous())
        reloaded.clear()
        assertEquals(emptyList<String>(), ShellHistory(file).load().items)
        assertTrue(ShellHistory(File(dir, "missing.txt")).load().items.isEmpty())
    }

    @Test
    fun `presets use the running install's skate, or Gradle from source`(@TempDir temp: File) {
        val project = "/tmp/My Game/My Game.skateproject"
        val jar = File(temp, "install/lib/skate.jar").apply { parentFile.mkdirs(); createNewFile() }
        File(temp, "install/bin").mkdirs()
        File(temp, "settings.gradle").createNewFile()
        fun commands(codeSource: File) =
            ShellPresets.all(SkateLauncher.beside(codeSource, windows = true), project).map { it.command }

        val gradlew = File(temp, "gradlew.bat").path
        assertEquals(
            "\"$gradlew\" -q -p \"${temp.path}\" :tools:cli:run --args=\"validate '$project'\"",
            commands(jar)[1],
        )
        File(temp, "install/bin/skate.bat").createNewFile()
        assertEquals(listOf("help", "validate .", "run . --frames 120", "pack .").map { "skate $it" }, commands(jar))
        assertTrue(ShellPresets.all(SkateLauncher(null, null), project).isEmpty())
    }

    @Test
    fun `output buffer keeps the newest lines`() {
        val buffer = ShellOutputBuffer(maxLines = 3)
        buffer.addAll((1..5).map { ShellLine("l$it") })
        assertEquals(3, buffer.size)
        assertEquals("l3", buffer[0].text)
        assertEquals("l3\nl4\nl5", buffer.text())
    }

    @Test
    fun `shell window is listed under Debug`() {
        val w = object : EditorWindow("window.shell") { override fun imgui() {} }
        assertEquals(WindowCategory.DEBUG, WindowCategory.of(w))
    }
}
