package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GamepadOverlayEditorOnlyGuardTest {
    @Test
    fun GamepadPicture_IsDrawnOnlyByTheEditor() {
        val users = MainSources.files()
            .filter { file -> SourceIndex.lines(file).any { "XBOX_CONTROLLER" in it || "GamepadOverlay(" in it } }
            .map { MainSources.relative(it) }
        assertTrue("editor/ui/windows/input/GamepadOverlay.kt" in users, "the editor's gamepad picture moved: $users")
        assertEquals(
            listOf("engine/assets/defaults/EngineDefaults.kt"),
            users.filterNot { it.startsWith("editor/") },
            "exported games hold no editor classes, so only editor/ may draw the gamepad picture",
        )
    }
}
