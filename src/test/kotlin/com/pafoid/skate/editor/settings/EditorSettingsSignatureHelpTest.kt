package com.pafoid.skate.editor.settings

import com.pafoid.skate.engine.assets.serialization.Serializer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The parameter-hints toggle is on by default, round-trips and older configs load with it on. */
class EditorSettingsSignatureHelpTest {
    private val serializer = Serializer()

    @Test
    fun SignatureHelp_DefaultsOnAndRoundTrips() {
        assertTrue(EditorSettings().signatureHelp)
        val saved = EditorSettings(signatureHelp = false)
        val loaded = serializer.decode<EditorSettings>(serializer.encode(saved))
        assertFalse(loaded.signatureHelp)
        assertEquals(saved, loaded)
        assertTrue(serializer.decode<EditorSettings>("""{"language":"en"}""").signatureHelp)
    }
}
