package com.pafoid.skate.engine.render.terrain.deform

import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import com.pafoid.skate.engine.terrain.surface.TrailDecay
import com.pafoid.skate.engine.terrain.surface.TrailStampKind
import com.pafoid.skate.engine.terrain.surface.TrailStore
import com.pafoid.skate.engine.terrain.surface.TrailSurfaceLookup
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.floor

/**
 * REN-61 (REN-44 §4.1, §10): the deformation clipmap keeps every stamp at its world position while the camera moves
 * (toroidal addressing), fills only the strips that come into view, and patches changed tiles.
 */
class DeformationFieldTest {
    private val n = 64
    /** The texture as the GPU would hold it. */
    private val texture = ByteArray(n * n)
    private val field = DeformationField(n, { x, y, w, h, data, offset, stride ->
        for (r in 0 until h) System.arraycopy(data, offset + r * stride, texture, (y + r) * n + x, w)
    }, step = 4)

    private val sand = TrailSurfaceLookup { _, _ -> SurfaceTypes.SAND }

    private fun TrailStore.disc(x: Float, z: Float, kind: TrailStampKind = TrailStampKind.FOOT) = stamp(x, z, x, z, 0.12f, 1f, kind, 0f, sand)

    /** The texel the shader reads for world ([x], [z]): texture coordinate = world / (size · texel), repeating. */
    private fun read(x: Float, z: Float): Int {
        val gx = floor(x / TrailStore.TEXEL).toInt()
        val gz = floor(z / TrailStore.TEXEL).toInt()
        return texture[Math.floorMod(gz, n) * n + Math.floorMod(gx, n)].toInt() and 255
    }

    private val full = DeformationField.encode(SurfaceTypes.SAND.sinkDepth)

    @Test
    fun TheWindowFollowsTheCamera_StampsStayAtTheirWorldPosition_AndOnlyExposedStripsUpload() {
        val store = TrailStore()
        store.disc(0.025f, 0.025f)
        val sources = listOf(TrailSource(store, 0f, 0f))
        field.update(0f, 0f, sources)
        assertEquals(n.toLong() * n, field.texelsWritten, "the first frame fills the whole window")
        assertEquals(full, read(0.03f, 0.03f))

        // A stamp beyond the current window (1.6 m wide), then the camera walks over to it
        store.disc(2.525f, 0.025f)
        field.update(0f, 0f, sources)
        field.update(2f, 0f, sources)
        assertTrue(field.minX <= 2.525f && 2.525f < field.minX + field.sideMetres, "the window moved to the camera")
        assertEquals(full, read(2.53f, 0.03f), "the new stamp shows at its world position")
        assertEquals(0, read(0.03f, 0.03f), "the old one scrolled out; its texels were reused and cleared")
        assertEquals(40L * n, field.texelsWritten, "only the 40 columns that came into view upload")

        // Back again: the strip that comes into view is filled from the store, so the first stamp is back
        field.update(0f, 0f, sources)
        assertEquals(full, read(0.03f, 0.03f))
        assertEquals(0, read(2.53f, 0.03f))
    }

    @Test
    fun ScrollingDiagonally_FillsBothStrips_AndTheTextureMatchesAFreshFill() {
        val store = TrailStore()
        for (i in -40..40 step 3) for (j in -40..40 step 5) store.disc(i * 0.1f + 0.025f, j * 0.1f + 0.025f)
        val sources = listOf(TrailSource(store, 0.3f, -0.7f))
        field.update(0f, 0f, sources)
        for ((cx, cz) in listOf(0.5f to 0.4f, 1.2f to -0.9f, -2f to 1.5f, 0.1f to 0.1f)) {
            field.update(cx, cz, sources)
            val fresh = ByteArray(n * n)
            DeformationField(n, { x, y, w, h, data, offset, stride ->
                for (r in 0 until h) System.arraycopy(data, offset + r * stride, fresh, (y + r) * n + x, w)
            }, step = 4).update(cx, cz, sources)
            assertTrue(texture.contentEquals(fresh), "after scrolling to ($cx, $cz) the texture equals a full fill")
        }
    }

    @Test
    fun ChangedAndFadedTiles_ArePatched_WithoutAFullRefresh() {
        val store = TrailStore()
        val sources = listOf(TrailSource(store, 0f, 0f))
        field.update(0f, 0f, sources)
        store.disc(0.525f, 0.525f)
        field.update(0f, 0f, sources)
        assertEquals(full, read(0.53f, 0.53f))
        assertTrue(field.texelsWritten < n.toLong() * n, "a new tile is patched, not the whole field: ${field.texelsWritten}")

        store.decay(TrailStore.FAST_RECOVERY_SECONDS, TrailDecay.FAST, 10)
        assertEquals(0, store.tileCount)
        field.update(0f, 0f, sources)
        assertEquals(0, read(0.53f, 0.53f), "the faded tile is cleared")
    }

    @Test
    fun AClearedStore_AMovedTerrain_OrARemovedTerrain_RefreshTheWholeWindow() {
        val store = TrailStore()
        store.disc(0.025f, 0.025f)
        val source = TrailSource(store, 0f, 0f)
        field.update(0f, 0f, listOf(source))

        source.originX = 0.5f
        field.update(0f, 0f, listOf(source))
        assertEquals(n.toLong() * n, field.texelsWritten)
        assertEquals(full, read(0.53f, 0.03f), "the trail moves with its terrain")
        assertEquals(0, read(0.03f, 0.03f))

        store.clear()
        field.update(0f, 0f, listOf(source))
        assertEquals(0, read(0.53f, 0.03f))

        store.disc(0.025f, 0.025f)
        field.update(0f, 0f, listOf(source))
        field.update(0f, 0f, emptyList())
        assertEquals(n.toLong() * n, field.texelsWritten, "a terrain that went away is wiped")
        assertTrue(texture.all { it.toInt() == 0 })
    }
}
