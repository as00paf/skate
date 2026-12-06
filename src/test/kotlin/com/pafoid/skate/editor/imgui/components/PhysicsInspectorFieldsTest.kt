package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.components.CapsuleCollider3D
import com.pafoid.skate.engine.ecs.components.CylinderCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.CollisionLayerTable
import com.pafoid.skate.engine.physics3d.LayerMask
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** PHY-36: collider and rigid body inspector ranges, layer mask widget and translations. */
class PhysicsInspectorFieldsTest {

    private fun range(c: Class<*>, f: String) = FieldRange.of(c.getDeclaredField(f))

    private fun strings(locale: String) = StringManager(mockk(relaxed = true), "en").apply {
        loadStrings(Assets.Strings.EDITOR_STRINGS)
        if (locale != "en") setLocale(locale)
    }

    @Test
    fun ColliderSizes_HaveMinimumsAndAxisIsZeroToTwo() {
        for (c in listOf(CapsuleCollider3D::class.java, CylinderCollider3D::class.java)) {
            assertEquals(0.001f, range(c, "radius").clamp(-1f), c.simpleName)
            assertEquals(0f, range(c, "height").clamp(-1f), c.simpleName)
            assertEquals(0, range(c, "axis").clamp(-4))
            assertEquals(2, range(c, "axis").clamp(9))
        }
        assertEquals(0f, range(CylinderCollider3D::class.java, "margin").clamp(-0.5f))
        assertEquals(1f, range(CylinderCollider3D::class.java, "margin").clamp(5f))
    }

    @Test
    fun RigidBody_RestitutionIsZeroToOne() {
        val r = range(RigidBody3D::class.java, "restitution")
        assertEquals(0f, r.clamp(-1f))
        assertEquals(1f, r.clamp(2f))
    }

    @Test
    fun RigidBody_LayerFieldsUseTheLayerMaskWidget() {
        for (f in listOf("collisionLayer", "collisionMask")) {
            assertTrue(RigidBody3D::class.java.getDeclaredField(f).isAnnotationPresent(LayerMask::class.java), f)
        }
        assertFalse(RigidBody3D::class.java.getDeclaredField("mass").isAnnotationPresent(LayerMask::class.java))
    }

    @Test
    fun LayerSummary_IsTranslated() {
        val en = strings("en")
        assertEquals("Everything", LayerMaskField.summary(en, ALL_LAYERS))
        assertEquals("Default, Layer 2", LayerMaskField.summary(en, 5))
        assertEquals("5 layers", LayerMaskField.summary(en, 31))
        val fr = strings("fr")
        assertEquals("Rien", LayerMaskField.summary(fr, 0))
        assertEquals("Couche 3", LayerMaskField.summary(fr, 8))
    }

    @Test
    fun LayerNames_ComeFromTheProjectTable_ElseTranslatedDefaults() {
        val table = CollisionLayerTable().withName(2, "Player")
        assertEquals("Player", LayerMaskField.layerName(strings("en"), 2, table))
        assertEquals("Défaut", LayerMaskField.layerName(strings("fr"), 0, table))
        assertEquals("Couche 5", LayerMaskField.layerName(strings("fr"), 5, table))
        assertEquals("Default, Player", LayerMaskField.summary(strings("en"), 5, table))
    }

    @Test
    fun Fields_HaveFrenchLabelsAndTooltips() {
        val en = strings("en")
        val fr = strings("fr")
        val fields = listOf("CapsuleCollider3D" to listOf("radius", "height", "axis", "offset"),
            "CylinderCollider3D" to listOf("radius", "height", "axis", "offset", "margin"),
            "RigidBody3D" to listOf("restitution", "collisionLayer", "collisionMask", "isTrigger"))
        for ((type, names) in fields) for (n in names) for (suffix in listOf("", ".tooltip")) {
            val key = "component.$type.$n$suffix"
            val e = en.getString(key)
            val f = fr.getString(key)
            assertFalse(e.startsWith("!!"), key)
            assertFalse(f.startsWith("!!"), key)
            if (suffix.isNotEmpty()) assertTrue(e != f, "$key is not translated")
        }
    }
}
