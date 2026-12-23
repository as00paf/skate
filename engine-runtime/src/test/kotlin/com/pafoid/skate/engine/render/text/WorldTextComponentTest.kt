package com.pafoid.skate.engine.render.text

import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.ComponentCategory
import com.pafoid.skate.engine.ecs.components.ComponentRegistry
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WorldTextComponentTest {
    @Test
    fun WorldTextComponent_IsAddableUnderRendering() {
        val entry = checkNotNull(ComponentRegistry.entry(WorldTextComponent::class))
        assertTrue(entry.addable)
        assertEquals(ComponentCategory.RENDERING, entry.category)
    }

    @Test
    fun WorldTextComponent_SavesEveryFieldAndNoRuntimeState() {
        val serializer = Serializer()
        val text = WorldTextComponent(
            key = "sign", args = listOf("@item", "2"), text = "plain", size = 0.8f, facing = WorldTextFacing.FLOOR,
            color = Vector4f(0.1f, 0.2f, 0.3f, 0.4f), outline = 0.6f, alignX = 0f, alignY = 1f,
            fontPath = "engine:Fonts/VictorMono-Regular.ttf",
        )
        val json = serializer.encode<Component>(text)
        val back = serializer.decode<Component>(json) as WorldTextComponent

        assertTrue("cache" !in json && "label" !in json, json)
        assertEquals(text.key, back.key)
        assertEquals(text.args, back.args)
        assertEquals(text.text, back.text)
        assertEquals(text.size, back.size)
        assertEquals(text.facing, back.facing)
        assertEquals(text.color, back.color)
        assertEquals(text.outline, back.outline)
        assertEquals(text.alignX, back.alignX)
        assertEquals(text.alignY, back.alignY)
        assertEquals(text.fontPath, back.fontPath)
    }
}
