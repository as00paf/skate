package com.pafoid.skate.editor.imgui

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Paths
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.readText

/**
 * Every editor modal opens through [ModalPopup.begin] (or [EditorModal], which uses it), so each one that can
 * be cancelled shows a close (X) button in its title bar. A direct `ImGui.beginPopupModal` would bring back a dialog
 * without one.
 */
class ModalCloseButtonGuardTest {

    private val root = Paths.get(System.getProperty("user.dir")).toAbsolutePath()

    @Test
    fun EditorModals_OpenThroughModalPopup() {
        val editor = root.resolve("src/main/kotlin/com/pafoid/skate/editor")
        val modalFile = editor.resolve("imgui/EditorModal.kt")
        val violations = Files.walk(editor).use { s -> s.filter { it.toString().endsWith(".kt") }.toList() }
            .filter { it != modalFile && it.readText().contains("beginPopupModal(") }
            .map { root.relativize(it).invariantSeparatorsPathString }
        assertTrue(violations.isEmpty(), "Use ModalPopup.begin (it adds the X):\n" + violations.joinToString("\n"))
    }
}
