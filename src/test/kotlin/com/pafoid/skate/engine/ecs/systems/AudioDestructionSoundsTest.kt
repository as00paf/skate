package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.SoundBuffer
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.audio.DestructionAudioConfig
import com.pafoid.skate.engine.audio.FakeAudioBackend
import com.pafoid.skate.engine.audio.WaterAudioConfig
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.DestructionMode
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.DestructibleDamaged
import com.pafoid.skate.engine.events.Fractured
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.lwjgl.openal.AL10.AL_STOPPED
import java.io.File
import kotlin.io.path.createTempDirectory

/** AUD-21 (PHY-29 §8, 29e): a break on Fractured and a crack on DestructibleDamaged, from the prop's surface set. */
class AudioDestructionSoundsTest {

    private val dir = createTempDirectory("aud21").toFile()
    private val buffers = linkedMapOf<String, Int>()
    private fun clip(set: String): String {
        val path = File(dir, "$set.wav").apply { writeBytes(ByteArray(1)) }.path
        buffers[path] = 200 + buffers.size
        return path
    }

    private val sets = listOf(
        "destruction.wood.break", "destruction.wood.crack", "destruction.glass.break", "destruction.glass.crack",
        "destruction.stone.break", "destruction.stone.crack", "destruction.metal.break", "destruction.metal.crack",
    ).associateWith { listOf(clip(it)) }

    private fun buffer(set: String): Int = buffers.getValue(sets.getValue(set).single())

    private val al = FakeAudioBackend()
    private val logger = mockk<LoggerService>(relaxed = true)
    private val cameraManager = mockk<CameraManager>(relaxed = true).also {
        every { it.camera } returns CameraComponent()
        every { it.transform } returns Transform()
    }
    private val assets = mockk<AssetsManager>(relaxed = true).also {
        every { it.getSound(any()) } answers { SoundBuffer(firstArg()).apply { bufferId = buffers[firstArg()] ?: 1 } }
    }
    private val events = EventSystem(logger)
    private val scene = Scene("destruction").apply { isRunning = true }
    private val system = AudioSystem(AudioEngine(logger, al.backend), logger, assets, cameraManager, eventSystem = events).also {
        it.waterAudio = WaterAudioConfig(enabled = false)
        // Full volume everywhere in the test, so gains compare across positions
        it.destructionAudio = DestructionAudioConfig(clips = sets, minDistance = 100f, maxDistance = 200f)
        it.init(scene)
    }

    @AfterEach
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun frame() = system.update(1f / 60f)

    private fun prop(surface: String): GameObject =
        GameObject("Prop").addComponent(Transform()).addComponent(DestructibleComponent(surface = surface)).also { scene.addChild(it) }

    private fun playing(set: String) = al.sources.values.filter { it.buffer == buffer(set) && it.isPlaying }

    private fun breakOf(target: GameObject, surface: String, impulse: Float = 400f, at: Vector3f = Vector3f(1f, 0f, 2f)) =
        events.publish(Fractured(target, Vector3f(at), impulse, surface, DestructionMode.REMOVE, pieces = 0))

    private fun damage(target: GameObject, amount: Float, remaining: Float = 50f, at: Vector3f = Vector3f(1f, 0f, 2f)) =
        events.publish(DestructibleDamaged(target, amount, remaining, Vector3f(at), "impact"))

    @Test
    fun Fractured_PlaysTheBreakSetOfItsSurface_AtTheBreakPoint() {
        for (surface in listOf("wood", "glass", "stone", "metal")) breakOf(prop(surface), surface)
        frame()
        for (surface in listOf("wood", "glass", "stone", "metal")) {
            val sound = playing("destruction.$surface.break").single()
            assertFalse(sound.looping)
            assertFalse(sound.relative)
            assertEquals(Vector3f(1f, 0f, 2f), sound.position)
        }
        assertEquals(4, al.sources.size)

        al.sources.values.forEach { it.state = AL_STOPPED }
        frame()
        assertTrue(al.sources.isEmpty(), "one-shots are released once played")
    }

    @Test
    fun Fractured_AnAliasedOrUnknownSurface_UsesItsBuiltInSet() {
        breakOf(prop("concrete"), "concrete")
        breakOf(prop("marshmallow"), "marshmallow")
        frame()
        assertEquals(1, playing("destruction.stone.break").size)
        assertEquals(1, playing("destruction.wood.break").size)
    }

    @Test
    fun Break_IsLouderForAHarderImpact() {
        breakOf(prop("glass"), "glass", impulse = 50f)
        frame()
        val soft = playing("destruction.glass.break").single().gain
        breakOf(prop("glass"), "glass", impulse = 900f)
        frame()
        val hard = playing("destruction.glass.break").maxOf { it.gain }
        assertTrue(hard > soft * 1.5f, "soft $soft, hard $hard")
    }

    @Test
    fun Damage_PlaysACrackOfThePropsSurface_ButNotBelowTheThreshold_NorOnTheBreakingHit() {
        val pane = prop("glass")
        damage(pane, amount = 2f) // a brush
        frame()
        assertTrue(al.sources.isEmpty())

        damage(pane, amount = 20f)
        frame()
        assertEquals(1, playing("destruction.glass.crack").size)

        val crate = prop("wood")
        damage(crate, amount = 120f, remaining = 0f) // breaks: the break is what is heard
        frame()
        assertTrue(playing("destruction.wood.crack").isEmpty())
    }

    @Test
    fun Cracks_HaveACooldownPerProp() {
        val fence = prop("metal")
        val other = prop("metal")
        damage(fence, 20f); damage(fence, 20f); damage(other, 20f)
        frame()
        assertEquals(2, playing("destruction.metal.crack").size)

        repeat(12) { frame() } // 0.2 s, past the 0.15 s cooldown
        damage(fence, 20f)
        frame()
        assertEquals(3, playing("destruction.metal.crack").size)
    }

    @Test
    fun Breaks_AreCappedPerFrame() {
        repeat(10) { breakOf(prop("stone"), "stone") }
        frame()
        assertEquals(4, playing("destruction.stone.break").size)
    }

    @Test
    fun Disabled_OrNotRunning_PlaysNothing_AndStopReleases() {
        system.destructionAudio = DestructionAudioConfig(enabled = false, clips = sets)
        breakOf(prop("wood"), "wood")
        frame()
        assertTrue(al.sources.isEmpty())

        system.destructionAudio = DestructionAudioConfig(clips = sets)
        breakOf(prop("wood"), "wood")
        frame()
        assertEquals(1, al.sources.size)
        scene.isRunning = false
        frame()
        assertTrue(al.sources.isEmpty())
    }
}
