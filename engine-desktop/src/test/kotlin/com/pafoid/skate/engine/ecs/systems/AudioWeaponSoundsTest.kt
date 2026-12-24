package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.SoundBuffer
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.audio.FakeAudioBackend
import com.pafoid.skate.engine.audio.WeaponAudioConfig
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.events.Exploded
import com.pafoid.skate.engine.gameplay.weapons.WeaponDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponDryFire
import com.pafoid.skate.engine.gameplay.weapons.WeaponFired
import com.pafoid.skate.engine.gameplay.weapons.WeaponImpact
import com.pafoid.skate.engine.gameplay.weapons.WeaponLibrary
import com.pafoid.skate.engine.gameplay.weapons.WeaponReloadFinished
import com.pafoid.skate.engine.gameplay.weapons.WeaponReloadStarted
import com.pafoid.skate.engine.gameplay.weapons.WeaponSet
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.lwjgl.openal.AL10.AL_STOPPED
import java.io.File

class AudioWeaponSoundsTest {
    private val clips = mutableListOf<String>()
    private val al = FakeAudioBackend()
    private val logger = mockk<LoggerService>(relaxed = true)
    private val cameraManager = mockk<CameraManager>(relaxed = true).also {
        every { it.camera } returns CameraComponent()
        every { it.transform } returns Transform()
    }
    private val assets = mockk<AssetsManager>(relaxed = true).also {
        every { it.getSound(any()) } answers {
            val path = firstArg<String>()
            if (path !in clips) clips += path
            SoundBuffer(path).apply { bufferId = FIRST_BUFFER + clips.indexOf(path) }
        }
    }
    private val events = EventSystem(logger)
    private val scene = Scene("weapons").apply { isRunning = true }
    private val engine = AudioEngine(logger, al.backend)
    private val defaults = EngineDefaultResolver()
    private val system = AudioSystem(
        engine, logger, assets, cameraManager, eventSystem = events, localPath = { defaults.resolve(it)?.path ?: it },
    ).also {
        it.weapons = WeaponLibrary().apply { define(WeaponSet(listOf(WeaponDefinition("muted", sounds = SILENT)))) }
        it.init(scene)
    }
    private val holder = shooter(Vector3f(1f, 0f, 2f))
    private val up = Vector3f(0f, 1f, 0f)

    private fun shooter(at: Vector3f) = GameObject("Shooter").addComponent(Transform(at))
        .addComponent(WeaponHolderComponent(eyeHeight = 1.5f)).also { scene.addChild(it) }

    private fun frame() = system.update(1f / 60f)

    private fun setOf(source: FakeAudioBackend.Source) =
        File(clips[source.buffer - FIRST_BUFFER]).nameWithoutExtension.substringBeforeLast('_')

    private fun heard(): Map<String, List<Vector3f>> = al.playing.groupBy(::setOf) { it.position }

    private fun fire(by: GameObject = holder, weapon: String = "rifle") =
        events.publish(WeaponFired(by, weapon, by.worldPosition.add(0f, 1.5f, 0f), Vector3f(0f, 0f, 1f)))

    private fun impact(at: Vector3f, surface: String = "metal", weapon: String = "rifle") =
        events.publish(WeaponImpact(holder, weapon, null, at, up, surface))

    @Test
    fun EachEvent_StartsItsSetAtItsPoint() {
        val eye = Vector3f(1f, 1.5f, 2f)
        val wall = Vector3f(0f, 1f, 8f)
        fire()
        events.publish(WeaponDryFire(holder, "rifle"))
        events.publish(WeaponReloadStarted(holder, "rifle", 2f))
        events.publish(WeaponReloadFinished(holder, "rifle", 30))
        impact(wall)
        events.publish(Exploded(holder, holder, Vector3f(4f, 0f, 9f), up, "concrete", 4f, weaponId = "launcher"))
        frame()
        val expected = mapOf(
            "shot" to listOf(eye), "dry_fire" to listOf(eye), "reload" to listOf(eye), "reload_end" to listOf(eye),
            "impact_metal" to listOf(wall), "explosion" to listOf(Vector3f(4f, 0f, 9f)),
        )
        assertEquals(expected, heard())
        assertTrue(al.playing.none { it.looping || it.relative })

        al.sources.values.forEach { it.state = AL_STOPPED }
        frame()
        assertTrue(al.sources.isEmpty(), "one-shots are released once played")
    }

    @Test
    fun TenShotsPerSecond_StayWithinTheVoiceBudget_AndEveryShotIsHeard() {
        val config = WeaponAudioConfig()
        val shooters = listOf(holder) + List(5) { shooter(Vector3f(3f * it, 0f, -4f)) }
        val budget = with(config) { shot.maxVoices + handling.maxVoices + impact.maxVoices + explosion.maxVoices }
        assertTrue(budget < engine.voices.maxVoices, "$budget voices leave room for other sounds")
        repeat(SHOTS) {
            val before = al.sources.keys.toSet()
            fire()
            impact(Vector3f(0f, 1f, 5f))
            frame()
            val started = al.sources.values.filter { it.id !in before }.map(::setOf)
            assertEquals(listOf("shot", "impact_metal"), started, "shot $it")
            assertTrue(heard().getValue("shot").size <= config.maxShotsPerHolder)
            assertTrue(al.sources.size <= config.maxShotsPerHolder + config.impact.maxVoices)
            repeat(FRAMES_BETWEEN_SHOTS - 1) { frame() }
        }
        repeat(SHOTS) {
            shooters.forEach { by ->
                fire(by)
                impact(Vector3f(0f, 1f, 5f))
            }
            events.publish(Exploded(null, null, Vector3f(0f, 0f, 6f), up, "", 4f))
            frame()
            assertTrue(engine.voices.activeCount <= budget, "${engine.voices.activeCount} voices")
            assertEquals(engine.voices.activeCount, al.sources.size)
        }
    }

    @Test
    fun AMutedWeapon_IsSilent() {
        fire(weapon = "muted")
        impact(Vector3f(), weapon = "muted")
        frame()
        assertTrue(al.sources.isEmpty())
    }

    @Test
    fun Shot_MovesWithItsHolder() {
        fire()
        frame()
        holder.addComponent(Transform(Vector3f(3f, 0f, 2f)))
        frame()
        assertEquals(listOf(Vector3f(3f, 1.5f, 2f)), heard()["shot"])
    }

    @Test
    fun Disabled_OrNotRunning_PlaysNothing_AndStopReleases() {
        system.weaponAudio = WeaponAudioConfig(enabled = false)
        fire()
        frame()
        assertTrue(al.sources.isEmpty())
        system.weaponAudio = WeaponAudioConfig()
        fire()
        frame()
        assertFalse(al.sources.isEmpty())
        scene.isRunning = false
        fire()
        frame()
        assertTrue(al.sources.isEmpty())
        scene.isRunning = true
        frame()
        assertTrue(al.sources.isEmpty(), "a shot from before the stop is forgotten")
    }

    private companion object {
        const val FIRST_BUFFER = 100
        const val SHOTS = 30
        const val FRAMES_BETWEEN_SHOTS = 6
        val SILENT = mapOf("shot" to "none", "impact" to "none")
    }
}
