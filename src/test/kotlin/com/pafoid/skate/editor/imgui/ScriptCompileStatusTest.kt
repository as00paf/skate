package com.pafoid.skate.editor.imgui

import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.StringManager
import io.mockk.mockk
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ScriptCompileStatusTest {

    @Test
    fun ScriptCompileStatus_ShowsLabelOnlyWhileCompiling() {
        var compiling = false
        val strings = StringManager(mockk(relaxed = true), "en").apply { loadStrings(Assets.Strings.EDITOR_STRINGS) }
        val status = ScriptCompileStatus({ compiling }, strings::getString)

        assertNull(status.text())
        compiling = true
        assertEquals("Compiling scripts…", status.text())
    }
}
