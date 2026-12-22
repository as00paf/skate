package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.project.NewProject
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.actions.RecordingProject
import com.pafoid.skate.engine.core.Engine
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The New Project dialog's close (X) button cancels: the wizard hides and no project is created. */
class ProjectWizardCloseTest {
    @AfterEach
    fun resetViews() = EditorViews.reset()

    @Test
    fun CloseButton_HidesTheWizard_AndCreatesNothing() {
        val engine = Engine()
        val created = RecordingProject().install().created
        val window = ProjectWizardWindow(engine)
        window.isOpen.set(true)

        assertTrue(window.pressClose())

        assertFalse(window.isOpen.get())
        assertEquals(emptyList<NewProject>(), created)
    }
}
