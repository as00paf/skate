package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.EnumLabels
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.components.AssetRef
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.DestructionMode
import com.pafoid.skate.engine.ecs.components.FractureSource
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** PHY-38: DestructibleComponent inspector ranges, pickers, saved state and translations. */
class DestructibleInspectorFieldsTest {

    private val type = DestructibleComponent::class.java
    private fun range(f: String) = FieldRange.of(type.getDeclaredField(f))

    private fun strings(locale: String) = StringManager(mockk(relaxed = true), "en").apply {
        loadStrings(Assets.Strings.EDITOR_STRINGS)
        if (locale != "en") setLocale(locale)
    }

    @Test
    fun NumericFields_AreClampedToTheirDesignRanges() {
        for (f in listOf("integrity", "impactThreshold", "impactDamagePerNs", "breakImpulse")) assertEquals(0f, range(f).clamp(-5f), f)
        assertEquals(4, range("maxRuntimePieces").clamp(1))
        assertEquals(16, range("maxRuntimePieces").clamp(40))
        assertEquals(12, range("maxRuntimePieces").clamp(12))
        assertEquals(0, range("fractureDepth").clamp(-1))
    }

    @Test
    fun AssetFields_UseFilteredPickers() {
        assertEquals(AssetFolder.MODELS, type.getDeclaredField("fracture").getAnnotation(AssetRef::class.java)?.kind)
        assertEquals(AssetFolder.PREFABS, type.getDeclaredField("brokenPrefab").getAnnotation(AssetRef::class.java)?.kind)
        assertEquals(null, type.getDeclaredField("surface").getAnnotation(AssetRef::class.java))
    }

    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class) // descriptor element access
    @Test
    fun BreakState_StaysSavedForReloadAndLateJoin() {
        // PHY-29 §9/§10: a broken prop must reload as its remains, so this state is serialized, not transient.
        val names = kotlinx.serialization.serializer(type).descriptor.let { d -> (0 until d.elementsCount).map(d::getElementName) }
        assertTrue(names.containsAll(listOf("broken", "integrity", "fractureSeed", "fracturePoint", "fractureDepth")), names.toString())
    }

    @Test
    fun EveryField_HasEnglishAndFrenchLabelAndTooltip() {
        val en = strings("en")
        val fr = strings("fr")
        val fields = listOf("mode", "integrity", "impactThreshold", "impactDamagePerNs", "fractureSource", "fracture", "maxRuntimePieces",
            "brokenPrefab", "breakImpulse", "surface", "debrisCollidesWithCharacters", "broken", "fractureSeed", "fracturePoint", "fractureDepth")
        for (f in fields) for (suffix in listOf("", ".tooltip")) {
            val key = "component.DestructibleComponent.$f$suffix"
            assertFalse(en.getString(key).startsWith("!!"), key)
            assertFalse(fr.getString(key).startsWith("!!"), key)
            if (suffix.isNotEmpty()) assertNotEquals(en.getString(key), fr.getString(key), "$key is not translated")
        }
    }

    @Test
    fun EnumValues_AreTranslated() {
        val en = strings("en")
        val fr = strings("fr")
        assertEquals("Shatter", EnumLabels.of(en, DestructionMode.SHATTER))
        assertEquals("Fracasser", EnumLabels.of(fr, DestructionMode.SHATTER))
        assertEquals("Pre-fractured", EnumLabels.of(en, FractureSource.PREFRACTURED))
        assertEquals("Prédécoupé", EnumLabels.of(fr, FractureSource.PREFRACTURED))
    }
}
