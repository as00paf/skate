package com.pafoid.skate.editor.project

import com.pafoid.skate.templates.TemplateRegistry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ProjectWizardNameTest {
    @TempDir
    lateinit var dir: File

    private fun wizard() = ProjectWizard().apply { setProjectLocation(dir.path) }

    @Test
    fun EveryTemplate_HasItsOwnValidName() {
        val names = TemplateRegistry.all().associate { it.id to ProjectWizard.defaultName(it.id) }
        assertEquals("SkateGame", names["skate-game"])
        assertEquals("MyGame", names["empty"])
        assertEquals("FallingBlocks", names["falling-blocks"])
        assertEquals("MarbleRun", names["marble-run"])
        assertEquals(names.size, names.values.toSet().size, "one name per template: $names")
        for ((id, name) in names) {
            val w = wizard().apply { setProjectName(name) }
            assertTrue(w.isProjectNameValid(), "$id: $name")
        }
    }

    @Test
    fun ChoosingATemplate_FillsItsName_AndChangingTemplateFollows() {
        val w = wizard()
        assertEquals("SkateGame", w.nameSuggestion(), "the default template on open")
        assertEquals("SkateGame", w.projectName)
        assertNull(w.nameSuggestion(), "unchanged: nothing to set")
        w.templateId = "falling-blocks"
        assertEquals("FallingBlocks", w.nameSuggestion())
        assertTrue(w.canCreate())
    }

    @Test
    fun TheName_IsUniqueInTheLocation() {
        File(dir, "FallingBlocks").mkdirs()
        File(dir, "FallingBlocks2").mkdirs()
        val w = wizard().apply { templateId = "falling-blocks" }
        assertEquals("FallingBlocks3", w.nameSuggestion())
        assertFalse(w.projectFileExists())

        File(dir, "FallingBlocks3").mkdirs() // created with that name; the wizard opens again
        assertNull(w.nameSuggestion(), "not re-checked every frame")
        w.recheckSuggestion()
        assertEquals("FallingBlocks4", w.nameSuggestion())

        val elsewhere = File(dir, "other").apply { mkdirs() }
        w.setProjectLocation(elsewhere.path)
        assertEquals("FallingBlocks", w.nameSuggestion(), "another location: re-checked")
    }

    @Test
    fun ATypedName_IsKept_WhenTheTemplateChanges_AndResetSuggestsAgain() {
        val w = wizard()
        w.nameSuggestion()
        w.setProjectName("Downtown")
        assertFalse(w.nameIsSuggestion)
        w.templateId = "parkour"
        assertNull(w.nameSuggestion(), "the user's name stays")
        assertEquals("Downtown", w.projectName)

        w.setProjectName("")
        assertEquals("Parkour", w.nameSuggestion(), "an emptied field gets the suggestion back")
        w.reset()
        w.setProjectLocation(dir.path)
        assertEquals("SkateGame", w.nameSuggestion())
    }
}
