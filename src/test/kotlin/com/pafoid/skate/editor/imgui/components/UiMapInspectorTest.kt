package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.engine.ui.UIMapComponent
import com.pafoid.skate.engine.ui.UIMapMarkerComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Paths
import java.util.Properties

class UiMapInspectorTest {
    private fun field(c: Class<*>, name: String) = c.getDeclaredField(name)

    private val mapFields =
        listOf("minX", "minZ", "maxX", "maxZ", "follow", "viewSize", "headingUp", "target", "openButton", "closeButton")
    private val markerFields =
        listOf("worldX", "worldZ", "worldWidth", "worldDepth", "tracksTarget", "follows", "showsFacing")

    private fun table(name: String): Properties = Properties().apply {
        Files.newBufferedReader(Paths.get("src/main/resources/editor/strings/$name")).use { load(it) }
    }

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

    @Test
    fun EveryField_HasAnEnglishAndFrenchLabelAndTooltip() {
        val en = table("gameui.properties")
        val fr = table("gameui_fr.properties")
        (mapFields + markerFields).forEach { f ->
            listOf("ui.inspector.$f", "ui.inspector.$f.tooltip").forEach { key ->
                assertTrue(!en.getProperty(key).isNullOrBlank(), "EN $key")
                assertTrue(!fr.getProperty(key).isNullOrBlank(), "FR $key")
                assertTrue(en.getProperty(key) != fr.getProperty(key), "FR $key is translated")
            }
        }
    }
}
