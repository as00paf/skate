package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.assets.loaders.SoundLoader
import com.pafoid.skate.engine.core.LoggerService
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/** AUD-21 (PHY-29 §8, 29e): break and crack sound sets per destructible surface. */
class DestructionAudioTest {

    @Test
    fun EveryBuiltIn_HasBreakAndCrackPlaceholders_ThatTheSoundLoaderDecodesAsMono() {
        val loader = SoundLoader(mockk<LoggerService>(relaxed = true))
        for (surface in DestructionSounds.BUILT_IN) {
            for (kind in DestructionSoundKind.entries) {
                val clips = DestructionSounds.placeholderClips(surface, kind)
                assertEquals(DestructionSounds.placeholderCount(kind), clips.size)
                for (clip in clips) {
                    assertTrue(clip.startsWith("engine:Sounds/Destruction/$surface/${kind.suffix}_"), clip)
                    val file = File("assets", clip.removePrefix("engine:"))
                    assertTrue(file.isFile, "missing $file")
                    val wav = loader.decodeWav(file)
                    assertEquals(1, wav.channels, "$file: 3D sounds must be mono")
                    assertTrue(wav.durationInSeconds in 0.1f..1.5f, "$file: ${wav.durationInSeconds} s")
                }
            }
        }
        assertEquals(4 * 5, DestructionSounds.ALL_PLACEHOLDERS.toSet().size)
    }

    @Test
    fun Resolve_KeepsBuiltIns_MapsCommonKeys_AndUnknownIsWood() {
        assertEquals("glass", DestructionSounds.resolve("glass"))
        assertEquals("metal", DestructionSounds.resolve(" Metal "))
        assertEquals("stone", DestructionSounds.resolve("concrete"))
        assertEquals("stone", DestructionSounds.resolve("rock"))
        assertEquals("glass", DestructionSounds.resolve("ice"))
        assertEquals("metal", DestructionSounds.resolve("coping"))
        assertEquals("wood", DestructionSounds.resolve("plywood"))
        assertEquals("wood", DestructionSounds.resolve("marshmallow"))
        assertEquals("wood", DestructionSounds.resolve(""))
    }

    @Test
    fun Clips_AKeysOwnOverrideWins_ThenItsBuiltInsOverride_ThenThePlaceholders() {
        val config = DestructionAudioConfig(
            clips = mapOf(
                "destruction.ice.break" to listOf("ice.wav"),
                "destruction.glass.break" to listOf("pane.wav"),
                "destruction.stone.crack" to emptyList(),
            ),
        )
        assertEquals(listOf("ice.wav"), config.clips("ice", DestructionSoundKind.BREAK))
        assertEquals(listOf("pane.wav"), config.clips("window", DestructionSoundKind.BREAK))
        assertEquals(DestructionSounds.placeholderClips("glass", DestructionSoundKind.CRACK), config.clips("ice", DestructionSoundKind.CRACK))
        assertTrue(config.clips("concrete", DestructionSoundKind.CRACK).isEmpty(), "an empty list mutes the set")
    }

    @Test
    fun Gains_RiseWithImpulseAndDamage_AndAnApiBreakIsFull() {
        assertEquals(1f, DestructionSounds.breakGain(0f, 600f), 1e-6f)
        assertEquals(DestructionSounds.MIN_BREAK_GAIN, DestructionSounds.breakGain(0.0001f, 600f), 1e-3f)
        assertEquals(1f, DestructionSounds.breakGain(900f, 600f), 1e-6f)
        assertTrue(DestructionSounds.breakGain(300f, 600f) < DestructionSounds.breakGain(500f, 600f))
        assertEquals(DestructionSounds.MIN_CRACK_GAIN, DestructionSounds.crackGain(0f, 50f), 1e-6f)
        assertEquals(1f, DestructionSounds.crackGain(80f, 50f), 1e-6f)
    }
}
