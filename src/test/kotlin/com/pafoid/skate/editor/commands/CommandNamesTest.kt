package com.pafoid.skate.editor.commands

import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.StringManager
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

private fun named(name: String): Command = mockk(relaxed = true) { every { getDisplayName() } returns name }

class CommandNamesTest {

    private fun strings(locale: String) = StringManager(mockk(relaxed = true), "en").apply {
        loadStrings(Assets.Strings.EDITOR_STRINGS)
        if (locale != "en") setLocale(locale)
    }

    private class UnkeyedTestCommand : Command by named("Move a → b")

    @Test
    fun CommandWithoutKey_FallsBackToItsDisplayName() {
        assertEquals("Move a → b", CommandNames.displayName(UnkeyedTestCommand(), strings("fr")))
    }
}
