package com.pafoid.skate.editor.commands

import com.pafoid.skate.editor.commands.project.CreateFileCommand
import com.pafoid.skate.editor.commands.project.MoveFileCommand
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.StringManager
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class CommandNamesTest {
    private fun strings(locale: String) = StringManager(mockk(relaxed = true), "en").apply {
        loadStrings(Assets.Strings.EDITOR_STRINGS)
        if (locale != "en") setLocale(locale)
    }

    @Test
    fun DisplayName_FillsTheLabelWithItsArguments() {
        val folder = CreateFileCommand("models", isDirectory = true, logger = mockk(relaxed = true))
        val move = MoveFileCommand("a.txt", "b", mockk(relaxed = true))

        assertEquals("Create Folder models", CommandNames.displayName(folder, strings("en")))
        assertEquals("Créer le dossier models", CommandNames.displayName(folder, strings("fr")))
        assertEquals("Move a.txt → b", CommandNames.displayName(move, strings("en")))
    }
}
