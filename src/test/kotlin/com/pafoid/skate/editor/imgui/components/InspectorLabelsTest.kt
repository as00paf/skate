package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.EnumLabels
import com.pafoid.skate.editor.imgui.InspectorLayout
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.prefab.PrefabOverrideKey
import io.mockk.mockk
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class InspectorLabelsTest {
    private val strings = StringManager(mockk(relaxed = true), "en").apply {
        loadStrings(Assets.Strings.EDITOR_STRINGS)
    }

    private fun cut(label: String, characters: Int) =
        InspectorLayout.fit(label, characters.toFloat()) { it.length.toFloat() }

    @Test
    fun CutLabel_IsAmbiguousOnlyWithinWhatItSharesWithAnother() {
        val labels = listOf("Auto Align Min Speed (m/s)", "Auto Align Delay (seconds)", "Minimum Distance From Wall")
        val shared = InspectorLabels.longestSharedPrefixes(labels)
        val ambiguous = labels.zip(shared) { label, prefix ->
            InspectorLayout.isAmbiguous(label, cut(label, 15), prefix)
        }
        assertEquals(listOf(true, true, false), ambiguous)
        assertFalse(InspectorLayout.isAmbiguous(labels[0], cut(labels[0], 40), shared[0]))
        assertFalse(InspectorLayout.isAmbiguous(labels[0], cut(labels[0], 20), shared[0]))
    }

    @Test
    fun SharedPrefix_FollowsTheLanguage() {
        val type = FollowCameraComponent::class.java
        assertTrue(InspectorLabels.sharedPrefix(strings, type, "autoAlignMinSpeed") >= "Auto Align M".length)
        strings.setLocale("fr")
        val label = strings.getString("component.FollowCameraComponent.autoAlignMinSpeed")
        val other = strings.getString("component.FollowCameraComponent.autoAlignMaxAngle")
        val shared = InspectorLabels.sharedPrefix(strings, type, "autoAlignMinSpeed")
        assertTrue(shared >= label.commonPrefixWith(other).length)
    }

    @Test
    fun Override_ShowsShownNamesAndPlainValues() {
        fun label(path: String, component: String, property: String): String {
            val key = PrefabOverrideKey.of(path, component, property)
            return InspectorLabels.override(strings, key, PrefabOverrideKey.label(key))
        }

        assertEquals("Post › Rigid Body › Mass", label("Post#0", "RigidBody3D#0", "mass"))
        assertEquals("Rigid Body#1", label("", "RigidBody3D#1", PrefabOverrideKey.REMOVED))
        assertEquals("Post#2", label("Post#2", PrefabOverrideKey.OBJECT, PrefabOverrideKey.REMOVED))
        assertEquals("Name", label("", PrefabOverrideKey.OBJECT, "name"))

        fun value(json: String) = InspectorLabels.json(Json.parseToJsonElement(json))
        assertEquals("1.0, 2.5, 0.0", value("""{"x":1.0,"y":2.5,"z":0.0}"""))
        val material = """{"baseColor":[1,0],"path":"a.png","map":null}"""
        assertEquals("Base color: 1, 0, Path: a.png, Map: -", value(material))
    }

    @Test
    fun EnumWithoutAKey_LosesItsCodeSpelling() {
        assertEquals("Wall run side", EnumLabels.readable("WALL_RUN_SIDE"))
        assertEquals("Half open", EnumLabels.readable("HalfOpen"))
    }
}
