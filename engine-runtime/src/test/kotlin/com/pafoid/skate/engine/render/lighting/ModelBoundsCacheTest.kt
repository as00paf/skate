package com.pafoid.skate.engine.render.lighting

import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.MeshPart
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

class ModelBoundsCacheTest {

    private fun model() = `3dModel`(mesh = listOf(MeshPart(vertices = floatArrayOf(-1f, 0f, 0f, 1f, 2f, 0f))))

    @Test
    fun ModelBounds_SameInstanceIsComputedOnce() {
        val m = model()
        assertSame(ModelBounds.of(m), ModelBounds.of(m))
        assertEquals(0f, ModelBounds.of(m).center.x, 1e-6f)
        assertEquals(1f, ModelBounds.of(m).center.y, 1e-6f)
    }

    /** A data-class key's hash changes when its mesh is replaced, which made an older cache miss every frame. */
    @Test
    fun ModelBounds_MutatedMeshOnEqualModelsDoesNotShareOrMissTheCache() {
        val a = model()
        val b = model() // equal by value, different instance
        val boundsA = ModelBounds.of(a)
        assertNotSame(boundsA, ModelBounds.of(b))
        a.mesh = a.mesh + MeshPart(vertices = floatArrayOf(0f, 0f, 0f))
        assertSame(boundsA, ModelBounds.of(a))
    }
}
