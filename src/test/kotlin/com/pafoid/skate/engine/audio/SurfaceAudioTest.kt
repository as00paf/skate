package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.assets.loaders.SoundLoader
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/** AUD-19 (REN-44 §6): surface sound sets, their placeholders, and the roll/slide loop cross-fade. */
class SurfaceAudioTest {

    @Test
    fun SetNames_FollowTheSurfacesAudioPrefix() {
        assertEquals("surface.sand.footstep", SurfaceSounds.setName(SurfaceTypes.SAND, SurfaceSoundKind.FOOTSTEP))
        assertEquals("surface.coping.slide", SurfaceSounds.setName(SurfaceTypes.COPING, SurfaceSoundKind.SLIDE))
    }

    @Test
    fun EveryBuiltIn_HasPlaceholderClipsOnDisk_ForEverySet_ThatTheSoundLoaderDecodesAsMono() {
        val loader = SoundLoader(mockk<LoggerService>(relaxed = true))
        for (surface in SurfaceTypes.ALL.filter { it !== SurfaceTypes.WATER }) {
            for (kind in SurfaceSoundKind.entries) {
                val clips = SurfaceSounds.placeholderClips(surface, kind)
                assertEquals(SurfaceSounds.placeholderCount(kind), clips.size, "${surface.id} $kind")
                for (clip in clips) {
                    assertTrue(clip.startsWith("engine:Sounds/Surfaces/${surface.id}/"), clip)
                    val file = File("assets", clip.removePrefix("engine:"))
                    assertTrue(file.isFile, "missing $file")
                    val wav = loader.decodeWav(file)
                    assertEquals(1, wav.channels, "$file: 3D sounds must be mono")
                    assertTrue(wav.durationInSeconds in 0.1f..1.5f, "$file: ${wav.durationInSeconds} s")
                }
            }
        }
        assertEquals(18 * 7, SurfaceSounds.ALL_PLACEHOLDERS.size)
        assertEquals(SurfaceSounds.ALL_PLACEHOLDERS.size, SurfaceSounds.ALL_PLACEHOLDERS.toSet().size)
    }

    @Test
    fun Water_UsesTheSplashes_AndNeverRollsOrSlides() {
        assertEquals(WaterAudio.DEFAULT_SPLASHES, SurfaceSounds.placeholderClips(SurfaceTypes.WATER, SurfaceSoundKind.FOOTSTEP))
        assertEquals(WaterAudio.DEFAULT_SPLASHES, SurfaceSounds.placeholderClips(SurfaceTypes.WATER, SurfaceSoundKind.LAND))
        assertTrue(SurfaceSounds.placeholderClips(SurfaceTypes.WATER, SurfaceSoundKind.ROLL).isEmpty())
        assertTrue(SurfaceSounds.placeholderClips(SurfaceTypes.WATER, SurfaceSoundKind.SLIDE).isEmpty())
    }

    @Test
    fun ConfigClips_OverrideOneSet_OthersKeepThePlaceholders() {
        val config = SurfaceAudioConfig(clips = mapOf("surface.sand.footstep" to listOf("a.wav", "b.wav"), "surface.ice.roll" to emptyList()))
        assertEquals(listOf("a.wav", "b.wav"), config.clips(SurfaceTypes.SAND, SurfaceSoundKind.FOOTSTEP))
        assertTrue(config.clips(SurfaceTypes.ICE, SurfaceSoundKind.ROLL).isEmpty(), "an empty list mutes the set")
        assertEquals(SurfaceSounds.placeholderClips(SurfaceTypes.SAND, SurfaceSoundKind.LAND), config.clips(SurfaceTypes.SAND, SurfaceSoundKind.LAND))
    }

    @Test
    fun FootstepMarkers_AreRecognisedByPrefix() {
        assertTrue(SurfaceSounds.isFootstep("footstep"))
        assertTrue(SurfaceSounds.isFootstep("Footstep_L"))
        assertTrue(SurfaceSounds.isFootstep("footstep.right"))
        assertFalse(SurfaceSounds.isFootstep("land"))
        assertFalse(SurfaceSounds.isFootstep("left_footstep"))
    }

    @Test
    fun LandGain_AndRollPitch_RiseWithSpeed() {
        assertEquals(SurfaceSounds.MIN_LAND_GAIN, SurfaceSounds.landGain(0f, 6f), 1e-6f)
        assertEquals(1f, SurfaceSounds.landGain(12f, 6f), 1e-6f)
        assertTrue(SurfaceSounds.landGain(3f, 6f) in SurfaceSounds.MIN_LAND_GAIN..1f)
        val config = SurfaceAudioConfig()
        assertEquals(config.minRollPitch, SurfaceSounds.rollPitch(0f, config), 1e-6f)
        assertEquals(config.maxRollPitch, SurfaceSounds.rollPitch(100f, config), 1e-6f)
        assertEquals(0.5f, SurfaceSounds.speedLevel(4f, 8f), 1e-6f)
    }

    private fun SurfaceLoopMix.settle(frames: Int = 120) = repeat(frames) { step(1f / 60f, 6f) }

    @Test
    fun LoopMix_AtABorder_SplitsTheLevelByTheBlendWeights() {
        val mix = SurfaceLoopMix()
        mix.setTargets(SurfaceTypes.SAND, 0.7f, SurfaceTypes.ROCK, 0.3f, 1f)
        mix.settle()
        assertEquals(0.7f, mix.gainOf(SurfaceTypes.SAND), 1e-5f)
        assertEquals(0.3f, mix.gainOf(SurfaceTypes.ROCK), 1e-5f)
    }

    @Test
    fun LoopMix_CrossingIntoAnotherSurface_FadesInsteadOfCutting_ThenDropsTheOldLayer() {
        val mix = SurfaceLoopMix()
        mix.setTargets(SurfaceTypes.SAND, 1f, SurfaceTypes.SAND, 0f, 1f)
        mix.settle()
        mix.setTargets(SurfaceTypes.ROCK, 1f, SurfaceTypes.ROCK, 0f, 1f)
        mix.step(1f / 60f, 6f)
        assertEquals(0.9f, mix.gainOf(SurfaceTypes.SAND), 1e-5f, "one frame later sand is still mostly there")
        assertEquals(0.1f, mix.gainOf(SurfaceTypes.ROCK), 1e-5f)

        val removed = mutableListOf<String>()
        mix.removeSilent { removed += it.surface.id }
        assertTrue(removed.isEmpty())
        mix.settle()
        mix.removeSilent { removed += it.surface.id }
        assertEquals(listOf("sand"), removed)
        assertEquals(1f, mix.gainOf(SurfaceTypes.ROCK), 1e-5f)
    }

    @Test
    fun LoopMix_Silence_FadesEveryLayerOut() {
        val mix = SurfaceLoopMix()
        mix.setTargets(SurfaceTypes.SAND, 0.5f, SurfaceTypes.ROCK, 0.5f, 0.8f)
        mix.settle()
        mix.silence()
        mix.settle()
        mix.removeSilent { }
        assertTrue(mix.isSilent)
    }

    @Test
    fun LoopMix_SameSurfaceTwice_GetsTheWholeLevel() {
        val mix = SurfaceLoopMix()
        mix.setTargets(SurfaceTypes.ICE, 0.6f, SurfaceTypes.ICE, 0.4f, 0.5f)
        mix.settle()
        assertEquals(1, mix.layers.size)
        assertEquals(0.5f, mix.gainOf(SurfaceTypes.ICE), 1e-5f)
    }
}
