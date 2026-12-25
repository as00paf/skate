package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.engine.assets.project.FileType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class ProjectWindowDoubleClickTest {
    @Test
    fun Skanim_OpensInTheAnimationEditor() {
        assertTrue(ProjectWindow.opensInAnimationEditor(File("Assets/Animations/Ollie.skanim")))
        assertTrue(ProjectWindow.opensInAnimationEditor(File("kick.SKANIM")))
        assertFalse(ProjectWindow.opensInAnimationEditor(File("rig.fbx")))
        assertTrue("skanim" in FileType.ANIMATION.extensions)
    }

    @Test
    fun ScriptsOfEveryLanguage_AndGameCode_OpenInTheScriptEditor() {
        val project = File("Game").absoluteFile
        val scripts = listOf("Assets/Scripts/A.kts", "Assets/Scripts/A.lua", "Assets/Scripts/A.TS", "Code/Game.kt")
        val opened = (scripts + "build.kt" + "notes.txt")
            .filter { ProjectWindow.opensInScriptEditor(File(project, it), project) }
        assertEquals(scripts, opened)
    }
}
