package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.core.StringSource
import com.pafoid.skate.engine.render.text.WorldTextComponent
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WorldTextInspectorTest {
    private val strings = StringManager(mockk<LoggerService>(relaxed = true)).apply {
        addStrings(StringSource.memory("t", mapOf(
            "t.properties" to "sign=Take %s\nitem=Sword".toByteArray(),
            "t_fr.properties" to "sign=Prendre %s\nitem=Lame".toByteArray(),
        )))
    }

    private fun preview(component: WorldTextComponent) = WorldTextPreview.of(component, strings)

    @Test
    fun Preview_ShowsTheKeysTextInTheGameLanguage() {
        val text = WorldTextComponent(key = "sign", args = listOf("@item"), text = "plain")
        assertEquals(WorldTextPreview("Take Sword", emptyList()), preview(text))
        strings.setLocale("fr")
        assertEquals("Prendre Lame", preview(text).text)
    }

    @Test
    fun Preview_ShowsPlainTextWithoutAKey() {
        assertEquals(WorldTextPreview("plain", emptyList()), preview(WorldTextComponent(text = "plain")))
    }

    @Test
    fun Preview_NamesEveryMissingKeyOnce() {
        val text = WorldTextComponent(key = "nope", args = listOf("@gone", "@gone", "@item", "@@bob", "5"))
        assertEquals(listOf("nope", "gone"), preview(text).missingKeys)
    }

    @Test
    fun PlainText_HasAMultilineBox_TheKeyDoesNot() {
        assertTrue(StringFields.isMultiline(WorldTextComponent::class.java.getDeclaredField("text")))
        assertFalse(StringFields.isMultiline(WorldTextComponent::class.java.getDeclaredField("key")))
    }
}
