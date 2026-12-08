package com.pafoid.skate.editor.ui.menus

import com.pafoid.skate.editor.events.WindowAction
import com.pafoid.skate.editor.ui.menus.WindowControlsModel.Button
import com.pafoid.skate.editor.ui.windows.project.ExportWizardWindow
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.StringManager
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** EDT-104: the Export button of the top bar, left of Settings, opens the export wizard (EDT-91) with a project open. */
class WindowControlsModelTest {
    @Test
    fun export_SitsLeftOfSettings_AtTheStartOfTheButtons() {
        assertEquals(
            listOf(Button.EXPORT, Button.SETTINGS, Button.SEARCH, Button.MINIMIZE, Button.MAXIMIZE_RESTORE, Button.CLOSE),
            WindowControlsModel.ORDER,
        )
    }

    @Test
    fun export_OpensTheExportWizard_OnlyWithAProject() {
        assertEquals(WindowAction.Show(ExportWizardWindow.NAME), WindowControlsModel.exportAction())
        assertTrue(WindowControlsModel.exportEnabled(hasProject = true))
        assertFalse(WindowControlsModel.exportEnabled(hasProject = false), "same rule as File › Export Project")
        assertEquals("tooltip.export", WindowControlsModel.exportTooltipKey(true))
        assertEquals("tooltip.export.no_project", WindowControlsModel.exportTooltipKey(false))
    }

    @Test
    fun tooltipsExistInEnglishAndFrench() {
        val strings = StringManager(mockk(relaxed = true), "en").apply { loadStrings(Assets.Strings.EDITOR_STRINGS) }
        for (locale in listOf("en", "fr")) {
            strings.setLocale(locale)
            for (key in listOf("tooltip.export", "tooltip.export.no_project")) {
                assertFalse(strings.getString(key).startsWith("!!"), "$locale $key")
            }
        }
    }
}
