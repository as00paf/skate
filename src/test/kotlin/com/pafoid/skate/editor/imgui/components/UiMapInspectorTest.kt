package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.engine.ui.UIMapComponent
import com.pafoid.skate.engine.ui.UIMapMarkerComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class UiMapInspectorTest {
    private fun field(c: Class<*>, name: String) = c.getDeclaredField(name)

    @Test
    fun ObjectNameFields_GetTheSceneObjectPicker() {
        listOf("target", "openButton", "closeButton").forEach {
            assertTrue(StringFields.isGameObjectRef(field(UIMapComponent::class.java, it)), it)
        }
        assertTrue(StringFields.isGameObjectRef(field(UIMapMarkerComponent::class.java, "follows")), "follows")
    }

    @Test
    fun Sizes_AreRanged_CoordinatesAreFree() {
        val viewSize = FieldRange.of(field(UIMapComponent::class.java, "viewSize"))
        assertEquals(1f, viewSize.clamp(-5f), "a minimap shows at least 1 m")
        listOf("worldWidth", "worldDepth").forEach {
            val r = FieldRange.of(field(UIMapMarkerComponent::class.java, it))
            assertEquals(0f, r.clamp(-1f), "$it: no negative area")
            assertEquals(0.1f, r.floatSpeed(0.5f))
        }
        listOf("minX", "minZ", "maxX", "maxZ").forEach {
            val r = FieldRange.of(field(UIMapComponent::class.java, it))
            assertFalse(r.bounded, "$it: any world coordinate")
            assertEquals(0.5f, r.floatSpeed(1f))
        }
        assertEquals(-1234f, FieldRange.of(field(UIMapMarkerComponent::class.java, "worldX")).clamp(-1234f))
    }
}
