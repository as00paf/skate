package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.components.CapsuleCollider3D
import com.pafoid.skate.engine.ecs.components.CylinderCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.physics3d.CollisionLayerTable
import com.pafoid.skate.engine.physics3d.LayerMask
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PhysicsInspectorFieldsTest {

    private fun range(c: Class<*>, f: String) = FieldRange.of(c.getDeclaredField(f))

    private fun strings(locale: String) = StringManager(mockk(relaxed = true), "en").apply {
        loadStrings(Assets.Strings.EDITOR_STRINGS)
        if (locale != "en") setLocale(locale)
    }

    @Test
    fun ColliderSizes_HaveMinimumsAndAxisIsZeroToTwo() {
        for ((c, minHeight) in mapOf(CapsuleCollider3D::class.java to 0f, CylinderCollider3D::class.java to 0.001f)) {
            assertEquals(0.001f, range(c, "radius").clamp(-1f), c.simpleName)
            assertEquals(minHeight, range(c, "height").clamp(-1f), c.simpleName)
            assertEquals(0, range(c, "axis").clamp(-4))
            assertEquals(2, range(c, "axis").clamp(9))
        }
        assertEquals(0.001f, range(CylinderCollider3D::class.java, "margin").clamp(-0.5f))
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
    fun LayerNames_ComeFromTheProjectTable_ElseTranslatedDefaults() {
        val table = CollisionLayerTable().withName(2, "Player")
        assertEquals("Player", LayerMaskField.layerName(strings("en"), 2, table))
        assertEquals("Défaut", LayerMaskField.layerName(strings("fr"), 0, table))
        assertEquals("Couche 5", LayerMaskField.layerName(strings("fr"), 5, table))
        assertEquals("Default, Player", LayerMaskField.summary(strings("en"), 5, table))
    }
}
