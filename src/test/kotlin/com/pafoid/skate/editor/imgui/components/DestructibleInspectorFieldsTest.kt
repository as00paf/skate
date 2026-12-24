package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.ecs.components.AssetRef
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DestructibleInspectorFieldsTest {

    private val type = DestructibleComponent::class.java
    private fun range(f: String) = FieldRange.of(type.getDeclaredField(f))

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
        // A broken prop must reload as its remains, so this state is serialized, not transient.
        val names = kotlinx.serialization.serializer(type).descriptor.let { d -> (0 until d.elementsCount).map(d::getElementName) }
        assertTrue(names.containsAll(listOf("broken", "integrity", "fractureSeed", "fracturePoint", "fractureDepth")), names.toString())
    }
}
