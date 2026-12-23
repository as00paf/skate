package com.pafoid.skate.editor.scripting.code

import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.ui.actions.CodeControls
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.actions.ScriptEditorControls
import com.pafoid.skate.editor.ui.handlers.EditorSceneRig
import com.pafoid.skate.editor.ui.handlers.projectIn
import com.pafoid.skate.engine.scripting.modules.CODE_DIR
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class CodeModuleControllerTest {
    @TempDir
    lateinit var dir: File

    private val rig = EditorSceneRig()
    private val opened = mutableListOf<String>()
    private val errors = mutableListOf<EditorError>()
    private lateinit var controller: CodeModuleController

    @BeforeEach
    fun setUp() {
        controller = CodeModuleController(EditorSession(rig.engine, projectIn(dir), rig.undo))
        controller.start()
        rig.events.subscribe<EditorError> { errors += it }
        EditorViews.scripts = object : ScriptEditorControls {
            override fun open(file: File, line: Int?) {
                opened += file.name
            }
        }
    }

    @AfterEach
    fun tearDown() {
        controller.close()
        EditorViews.reset()
    }

    @Test
    fun NewFile_WritesTheTemplateInCode_AndOpensIt() {
        EditorViews.code.newFile(File(dir, CODE_DIR), CodeFileKind.COMPONENT, "Spinner")

        assertTrue(File(dir, "$CODE_DIR/Spinner.kt").isFile)
        assertEquals(listOf("Spinner.kt"), opened)
        assertEquals(emptyList<EditorError>(), errors)
    }

    @Test
    fun NewFile_WithAnInvalidName_ShowsAnErrorAndWritesNothing() {
        EditorViews.code.newFile(File(dir, CODE_DIR), CodeFileKind.COMPONENT, "1 2")

        assertEquals("error.new_code.title", errors.single().titleKey)
        assertFalse(File(dir, CODE_DIR).exists())
    }

    @Test
    fun Close_TakesItsControlsBack() {
        controller.close()
        assertSame(CodeControls.None, EditorViews.code)
    }
}
