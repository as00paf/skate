package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.events.ProjectEvent.CreateProjectRequested
import com.pafoid.skate.engine.core.Engine
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The New Project dialog's close (X) button cancels: the wizard hides and no project is created. */
class ProjectWizardCloseTest {

    @Test
    fun CloseButton_HidesTheWizard_AndCreatesNothing() {
        val engine = Engine()
        val created = mutableListOf<CreateProjectRequested>()
        engine.eventSystem.subscribe(CreateProjectRequested::class) { created += it }
        val window = ProjectWizardWindow(engine)
        window.isOpen.set(true)

        assertTrue(window.pressClose())

        assertFalse(window.isOpen.get())
        assertEquals(emptyList<CreateProjectRequested>(), created)
    }
}
