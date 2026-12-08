package com.pafoid.skate.engine.render.material

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import io.mockk.mockk
import org.joml.Vector2f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** REN-32 (GPL-24 §6.4): tattoo layers are placed in the base texture's UV space and baked once per change. */
class TextureCompositorTest {
    private val device = FakeRhiDevice()

    @BeforeEach fun setUp() { RhiContext.device = device; TextureCompositor.requests.clear() }
    @AfterEach fun tearDown() { RhiContext.device = null; TextureCompositor.requests.clear() }

    private fun map(layer: CompositeLayer, x: Float, y: Float): Pair<Float, Float> {
        val r = layer.baseToLayer()
        return (r[0] * x + r[1] * y + r[2]) to (r[3] * x + r[4] * y + r[5])
    }

    private fun assertMaps(layer: CompositeLayer, base: Pair<Float, Float>, expected: Pair<Float, Float>) {
        val (u, v) = map(layer, base.first, base.second)
        assertEquals(expected.first, u, 1e-5f, "u of $base")
        assertEquals(expected.second, v, 1e-5f, "v of $base")
    }

    private val dummy = Texture()

    @Test
    fun Layer_PlacesItsSquareByOffsetScaleAndRotation() {
        val full = CompositeLayer(dummy)
        assertMaps(full, 0.3f to 0.7f, 0.3f to 0.7f)

        // A quarter-size tattoo with its lower-left corner at the centre of the texture
        val small = CompositeLayer(dummy, uvOffset = Vector2f(0.5f), uvScale = Vector2f(0.25f))
        assertMaps(small, 0.5f to 0.5f, 0f to 0f)
        assertMaps(small, 0.625f to 0.625f, 0.5f to 0.5f)
        assertMaps(small, 0.75f to 0.75f, 1f to 1f)

        // Turned 90° counter-clockwise about its centre: the layer's right edge points up
        val turned = CompositeLayer(dummy, uvOffset = Vector2f(0.5f), uvScale = Vector2f(0.25f), rotationDeg = 90f)
        assertMaps(turned, 0.625f to 0.75f, 1f to 0.5f)
        assertMaps(turned, 0.625f to 0.625f, 0.5f to 0.5f)

        // Non-uniform scale: a wide band
        val band = CompositeLayer(dummy, uvOffset = Vector2f(0f, 0.4f), uvScale = Vector2f(1f, 0.2f))
        assertMaps(band, 0.5f to 0.5f, 0.5f to 0.5f)
        assertMaps(band, 0f to 0.4f, 0f to 0f)
    }

    private fun texture(w: Int, h: Int) = Texture().apply { rhi = device.createTexture(TextureDesc(TextureType.TEXTURE_2D, PixelFormat.RGBA8, w, h)) }

    @Test
    fun Compositor_BakesOncePerChange_IntoTheSameTexture_AndReleases() {
        val shader = mockk<Shader>(relaxed = true)
        val compositor = TextureCompositor({ shader }, { device })
        val base = texture(64, 32)
        val tattoo = texture(16, 16)
        val composite = TextureComposite()
        composite.set(base, listOf(CompositeLayer(tattoo, Vector2f(0.1f), Vector2f(0.3f)), CompositeLayer(Texture()))) // the second isn't loaded
        assertFalse(composite.ready)

        assertEquals(1, compositor.process())
        assertTrue(composite.ready)
        assertEquals(1, device.targets.size)
        val target = device.targets.single()
        assertEquals(64, target.width); assertEquals(32, target.height)
        assertSame(target.colorTexture(), composite.texture.rhi)
        assertEquals(2, device.events.count { it.startsWith("draw ") }, "the base, then the loaded layer")
        assertEquals(0, compositor.process(), "nothing changed: no bake")

        // A change re-bakes into the same target and texture object
        val result = composite.texture
        composite.set(base, emptyList())
        device.events.clear()
        assertEquals(1, compositor.process())
        assertEquals(1, device.targets.size)
        assertSame(result, composite.texture)
        assertEquals(1, device.events.count { it.startsWith("draw ") })

        composite.release()
        compositor.process()
        assertTrue(target.closed)
        assertNull(composite.texture.rhi)
    }

    @Test
    fun Compositor_WithoutItsShader_KeepsRequestsQueued() {
        val composite = TextureComposite()
        composite.set(texture(4, 4), emptyList())
        assertEquals(0, TextureCompositor({ null }, { device }).process())
        assertEquals(1, TextureCompositor({ mockk(relaxed = true) }, { device }).process(), "baked once the shader is there")
        assertTrue(composite.ready)
    }
}
