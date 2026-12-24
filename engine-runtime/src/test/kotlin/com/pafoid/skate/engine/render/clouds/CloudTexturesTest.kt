package com.pafoid.skate.engine.render.clouds

import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.rhi.Wrap
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CloudTexturesTest {
    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)
    private val created = ArrayList<RhiTexture>()
    private val descs = ArrayList<TextureDesc>()
    private val device = mockk<RhiDevice> {
        every { createTexture(any()) } answers {
            descs += firstArg<TextureDesc>()
            mockk<RhiTexture>(relaxed = true).also { created += it }
        }
    }
    private var now = 0L

    private fun textures(fade: Float = 1f) =
        CloudTextures(scope, { device }, { now }, fadeSeconds = fade, weatherSize = 8, detailSize = 8)

    @Test
    fun Request_GeneratesOffTheCaller_ThenUploadsOnTheNextRequest() {
        val t = textures()
        assertFalse(t.request(7), "nothing before the generation ran")
        assertTrue(t.generating)
        assertTrue(created.isEmpty(), "no upload on the caller before the data exists")

        dispatcher.scheduler.advanceUntilIdle()
        assertTrue(t.request(7))
        assertEquals(7, t.seed)
        assertEquals(2, created.size)
        assertTrue(descs.all { it.type == TextureType.TEXTURE_2D && it.sampler.wrap == Wrap.REPEAT })
        assertTrue(descs.all { it.mipLevels > 1 })
        verify { created[0].upload(0, 0, any()) }
        verify { created[0].generateMips() }
    }

    @Test
    fun Request_SameSeed_DoesNotRegenerate() {
        val t = textures()
        t.request(7)
        dispatcher.scheduler.advanceUntilIdle()
        t.request(7)
        val weather = t.weather
        assertTrue(t.request(7))
        assertFalse(t.generating)
        assertSame(weather, t.weather)
        assertEquals(2, created.size)
    }

    @Test
    fun Request_NewSeed_KeepsTheOldTexturesUntilTheNewOnesAreDone() {
        val t = textures()
        t.request(1)
        dispatcher.scheduler.advanceUntilIdle()
        t.request(1)
        val old = t.weather
        assertTrue(t.request(2), "still drawable while the new seed generates")
        assertSame(old, t.weather)

        dispatcher.scheduler.advanceUntilIdle()
        t.request(2)
        assertNotSame(old, t.weather)
        assertEquals(2, t.seed)
        verify { old?.close() }
    }

    @Test
    fun Fade_RisesOverTheFadeTime_FromTheFirstUpload() {
        val t = textures(fade = 2f)
        assertEquals(0f, t.fade())
        t.request(3)
        dispatcher.scheduler.advanceUntilIdle()
        now = 5_000_000_000L
        t.request(3)
        assertEquals(0f, t.fade(), 1e-6f)
        now += 1_000_000_000L
        assertEquals(0.5f, t.fade(), 1e-6f)
        now += 5_000_000_000L
        assertEquals(1f, t.fade())
    }

    @Test
    fun Settled_WaitsForTheWantedSeed_AndSkipsTheFade() {
        val scope = CoroutineScope(Dispatchers.Default)
        val t = CloudTextures(scope, { device }, { now }, weatherSize = 8, detailSize = 8)
        t.settled = true
        assertTrue(t.request(1))
        assertEquals(1f, t.fade())
        assertTrue(t.request(2))
        assertEquals(2, t.seed, "not the old seed's textures")
        t.settled = false
        assertEquals(0f, t.fade(), "a live view still fades in")
        t.destroy()
    }

    @Test
    fun Destroy_ClosesTheTextures() {
        val t = textures()
        t.request(3)
        dispatcher.scheduler.advanceUntilIdle()
        t.request(3)
        t.destroy()
        assertNull(t.weather)
        assertNull(t.detail)
        created.forEach { verify { it.close() } }
    }
}
