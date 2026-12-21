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

class SurfaceAudioTest {

    @Test
    fun SetNames_FollowTheSurfacesAudioPrefix() {
        assertEquals("surface.sand.footstep", SurfaceSounds.setName(SurfaceTypes.SAND, SurfaceSoundKind.FOOTSTEP))
        assertEquals("surface.coping.slide", SurfaceSounds.setName(SurfaceTypes.COPING, SurfaceSoundKind.SLIDE))
    }

    @Test
    fun EveryBuiltInAndOverlay_HasPlaceholderClipsOnDisk_ForEverySet_ThatTheSoundLoaderDecodesAsMono() {
        val loader = SoundLoader(mockk<LoggerService>(relaxed = true))
        for (surface in SurfaceTypes.ALL + OverlaySurfaces.ALL) {
            for (kind in SurfaceSoundKind.entries) {
                if (surface === SurfaceTypes.WATER && !TyreSounds.isTyreKind(kind)) continue
                val clips = SurfaceSounds.placeholderClips(surface, kind)
                val noGrind = kind == SurfaceSoundKind.GRIND && !SurfaceSounds.hasGrindPlaceholder(surface)
                val noTyre = TyreSounds.isTyreKind(kind) && surface.id !in TyreSounds.PLACEHOLDERS
                val expected = if (noGrind || noTyre) 0 else SurfaceSounds.placeholderCount(kind)
                assertEquals(expected, clips.size, "${surface.id} $kind")
                for (clip in clips) {
                    assertTrue(clip.startsWith("engine:Sounds/Surfaces/${surface.id}/"), clip)
                    val file = File("assets", clip.removePrefix("engine:"))
                    assertTrue(file.isFile, "missing $file")
                    val wav = loader.decode(file.path)
                    assertEquals(1, wav.channels, "$file: 3D sounds must be mono")
                    assertTrue(wav.durationInSeconds in 0.1f..1.5f, "$file: ${wav.durationInSeconds} s")
                }
            }
        }
        val sets = "7 sets for 18 surfaces and 2 overlays, 2 grinds, 8 tyre and skid pairs"
        assertEquals(20 * 7 + 2 + 8 * 2, SurfaceSounds.ALL_PLACEHOLDERS.size, sets)
        assertEquals(SurfaceSounds.ALL_PLACEHOLDERS.size, SurfaceSounds.ALL_PLACEHOLDERS.toSet().size)
    }

    @Test
    fun Water_UsesTheSplashes_AndNeverRollsOrSlides() {
        assertEquals(WaterAudio.DEFAULT_SPLASHES, SurfaceSounds.placeholderClips(SurfaceTypes.WATER, SurfaceSoundKind.FOOTSTEP))
        assertEquals(WaterAudio.DEFAULT_SPLASHES, SurfaceSounds.placeholderClips(SurfaceTypes.WATER, SurfaceSoundKind.LAND))
        assertTrue(SurfaceSounds.placeholderClips(SurfaceTypes.WATER, SurfaceSoundKind.ROLL).isEmpty())
        assertTrue(SurfaceSounds.placeholderClips(SurfaceTypes.WATER, SurfaceSoundKind.SLIDE).isEmpty())
        assertTrue(SurfaceAudioConfig().clips(SurfaceTypes.WATER, SurfaceSoundKind.GRIND).isEmpty())
    }

    @Test
    fun TyreAndSkid_HavePlaceholdersOnTheEightRoadSurfaces_AndAreSilentElsewhere() {
        val config = SurfaceAudioConfig()
        val waterTyre = listOf("engine:Sounds/Surfaces/water/tyre_01.wav")
        assertEquals(waterTyre, config.clips(SurfaceTypes.WATER, SurfaceSoundKind.TYRE))
        val asphaltSkid = listOf("engine:Sounds/Surfaces/asphalt/skid_01.wav")
        assertEquals(asphaltSkid, config.clips(SurfaceTypes.ASPHALT, SurfaceSoundKind.SKID))
        assertEquals("surface.gravel.tyre", SurfaceSounds.setName(SurfaceTypes.GRAVEL, SurfaceSoundKind.TYRE))
        assertTrue(config.clips(SurfaceTypes.METAL, SurfaceSoundKind.TYRE).isEmpty())
        assertTrue(config.clips(SurfaceTypes.ICE, SurfaceSoundKind.SKID).isEmpty())
        val splashes = SurfaceSounds.ALL_PLACEHOLDERS.filter { it.startsWith("engine:Sounds/Water/") }
        assertTrue(splashes.isEmpty(), "the splashes are packed by water")
        val game = SurfaceAudioConfig(clips = mapOf("surface.metal.tyre" to listOf("Sounds/clank.wav")))
        assertEquals(listOf("Sounds/clank.wav"), game.clips(SurfaceTypes.METAL, SurfaceSoundKind.TYRE))
    }

    @Test
    fun Grind_PlaysCopingAndMetalGrindSets_OtherSurfacesFallBackToTheirSlide() {
        val config = SurfaceAudioConfig()
        val grind = SurfaceSoundKind.GRIND
        val metalGrind = listOf("engine:Sounds/Surfaces/metal/grind_01.wav")
        assertEquals(listOf("engine:Sounds/Surfaces/coping/grind_01.wav"), config.clips(SurfaceTypes.COPING, grind))
        assertEquals(metalGrind, config.clips(SurfaceTypes.METAL, grind))
        val concreteSlide = SurfaceSounds.placeholderClips(SurfaceTypes.CONCRETE, SurfaceSoundKind.SLIDE)
        assertEquals(concreteSlide, config.clips(SurfaceTypes.CONCRETE, grind))

        val game = SurfaceAudioConfig(clips = mapOf(
            "surface.concrete.slide" to listOf("ledge_slide.wav"),
            "surface.metal.slide" to listOf("metal_slide.wav"),
            "surface.coping.grind" to listOf("my_coping.wav"),
        ))
        assertEquals(listOf("ledge_slide.wav"), game.clips(SurfaceTypes.CONCRETE, grind), "the game's slide, too")
        assertEquals(metalGrind, game.clips(SurfaceTypes.METAL, grind), "a grind set beats a slide")
        assertEquals(listOf("my_coping.wav"), game.clips(SurfaceTypes.COPING, grind))
        assertEquals("surface.metal.grind", SurfaceSounds.setName(SurfaceTypes.METAL, SurfaceSoundKind.GRIND))
        assertTrue(SurfaceSounds.grindPitch(6f, config) > SurfaceSounds.grindPitch(1f, config))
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
