package com.pafoid.skate.game.samples

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.SoundBuffer
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.audio.AttenuationModel
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.audio.BusId
import com.pafoid.skate.engine.audio.FakeAudioBackend
import com.pafoid.skate.engine.audio.SpatialAudio
import com.pafoid.skate.engine.audio.WaterAudio
import com.pafoid.skate.engine.audio.WaterAudioConfig
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AudioListener
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.ecs.systems.AudioSystem
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.events.WaterEntered
import com.pafoid.skate.engine.getComponent
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.io.FileNotFoundException
import kotlin.io.path.createTempDirectory

private const val AMBIENCE_BUFFER = 22
private const val SPLASH_BUFFER = 11

/**
 * TLG-25 (AUD-15 check): the Feature Showcase pool's own water sounds, from the saved scene, on a fake OpenAL device.
 * The engine-wide water sounds are switched off here, so everything heard comes from the pool's `WaterComponent`
 * fields, and its `engine:` clips must resolve to the bundled files the way they do in the editor and an export.
 */
class FeatureShowcasePoolAudioTest {

    private val dir = createTempDirectory("tlg25").toFile()
    private val logger = mockk<LoggerService>(relaxed = true)
    private val al = FakeAudioBackend()
    private val events = EventSystem(logger)
    private val camera = Transform()
    private val cameraManager = mockk<CameraManager>(relaxed = true).also {
        every { it.camera } returns CameraComponent()
        every { it.transform } returns camera
    }
    private val loaded = mutableListOf<String>()
    private val assetsManager = mockk<AssetsManager>(relaxed = true).also {
        every { it.loadModel(any()) } returns `3dModel`(mesh = listOf(), skeleton = Skeleton(Bone(0, "root"), 1))
        every { it.loadAnimationSync(any()) } returns Animation("clip", emptyList(), 1f, "clip.fbx")
        every { it.getTexture(any()) } returns Texture()
        // Like the real loader: the file must exist at the resolved path.
        every { it.getSound(any()) } answers {
            val path = firstArg<String>()
            if (!File(path).isFile) throw FileNotFoundException(path)
            loaded += path
            SoundBuffer(path).apply { bufferId = if ("ambience" in File(path).name) AMBIENCE_BUFFER else SPLASH_BUFFER }
        }
    }
    private val transforms = TransformSystem()

    @AfterEach
    fun tearDown() {
        dir.deleteRecursively()
    }

    /** What a new project does: generate and save the showcase, then load it back from disk. */
    private fun loadShowcaseFromDisk(): Scene {
        val engine = mockk<Engine>(relaxed = true).also { every { it.assetsManager } returns assetsManager }
        val prefabs = PrefabsGenerator(engine).apply { projectAssetsDir = File(dir, "Assets").path + File.separator }
        val serializer = Serializer()
        val file = File(dir, "${FeatureShowcase.SCENE_NAME}.scene")
        file.writeText(serializer.encodeFile(FileKind.SCENE, FeatureShowcase.populate(Scene(FeatureShowcase.SCENE_NAME), prefabs)))
        return serializer.decodeFile<Scene>(FileKind.SCENE, file.readText())
    }

    private fun Scene.named(name: String): GameObject = children.single { it.name == name }

    private fun system(scene: Scene) =
        AudioSystem(AudioEngine(logger, al.backend), logger, assetsManager, cameraManager, AssetPaths()::localPath, events).also {
            // Engine-wide water sounds off: only the pool's own fields can make a sound.
            it.waterAudio = WaterAudioConfig(ambienceClip = "", splashClips = emptyList())
            it.init(scene)
        }

    private fun frame(system: AudioSystem, scene: Scene) {
        scene.children.firstOrNull { it.getComponent<AudioListener>() != null }?.getComponent<Transform>()?.translation?.set(camera.translation)
        scene.children.forEach { go -> go.getComponent<Transform>()?.let { transforms.updateTransform(it) } }
        transforms.updateTransform(camera)
        system.update(1f / 60f)
    }

    private val ambiences get() = al.sources.values.filter { it.buffer == AMBIENCE_BUFFER }
    private val splashes get() = al.sources.values.filter { it.buffer == SPLASH_BUFFER }

    private fun bundled(reference: String) = File(AssetPaths().localPath(reference)).canonicalFile

    @Test
    fun Pool_KeepsItsOwnWaterSoundsThroughSaveAndLoad() {
        val water = loadShowcaseFromDisk().named(FeatureShowcase.POOL).getComponent<WaterComponent>()!!
        assertEquals(WaterAudio.DEFAULT_AMBIENCE, water.ambienceClip)
        assertEquals(WaterAudioConfig().ambienceVolume, water.ambienceVolume)
        assertEquals(WaterAudio.DEFAULT_SPLASHES, water.splashClips)
        (WaterAudio.DEFAULT_SPLASHES + WaterAudio.DEFAULT_AMBIENCE).forEach { clip ->
            assertTrue(bundled(clip).isFile && bundled(clip).length() > 44, "bundled water clip missing: $clip -> ${bundled(clip)}")
        }
    }

    @Test
    fun Pool_AmbienceLoopsNearTheEdgeInPlay_FadesWithDistance_AndStopsOutOfReach() {
        val scene = loadShowcaseFromDisk()
        val pool = scene.named(FeatureShowcase.POOL)
        val water = pool.getComponent<WaterComponent>()!!
        val system = system(scene)
        frame(system, scene)
        val surface = pool.getComponent<Transform>()!!.worldMatrix.getTranslation(Vector3f())
        // 5 m south of the pool's south edge, at the water's height.
        camera.translation.set(surface).add(0f, 0f, FeatureShowcase.POOL_SIZE_Z / 2f + 5f)

        // Edit mode: silent.
        frame(system, scene)
        assertTrue(ambiences.isEmpty(), "water ambience plays in edit mode")

        scene.isRunning = true
        frame(system, scene)
        val loop = ambiences.single()
        assertTrue(loop.isPlaying && loop.looping, "the pool ambience does not loop")
        assertFalse(loop.relative)
        assertEquals(bundled(WaterAudio.DEFAULT_AMBIENCE), File(loaded.single { "ambience" in it }).canonicalFile)
        // From the nearest point of the surface, the edge in front of the listener.
        assertEquals(surface.z + FeatureShowcase.POOL_SIZE_Z / 2f, loop.position.z, 1e-3f)
        val config = WaterAudioConfig()
        val expected = system.audioEngine.mixer.sourceGain(BusId.SFX, water.ambienceVolume!!) * SpatialAudio.attenuation(
            AttenuationModel.LINEAR_CLAMPED, 5f, config.ambienceMinDistance, config.ambienceMaxDistance, 1f,
        )
        assertEquals(expected, loop.gain, 1e-4f)
        val near = loop.gain

        camera.translation.z += 10f
        frame(system, scene)
        assertTrue(ambiences.single().gain < near, "the ambience does not fade with distance")

        camera.translation.z += 30f // 45 m from the edge: beyond the 30 m reach
        frame(system, scene)
        assertTrue(ambiences.isEmpty(), "the ambience still plays 45 m away")
        verify(exactly = 0) { logger.log(match { it.startsWith("AudioSystem") }, LogLevel.WARN, any()) }
    }

    @Test
    fun Pool_ACrateLandingInTheWaterPlaysOneOfThePoolsSplashes() {
        val scene = loadShowcaseFromDisk()
        val pool = scene.named(FeatureShowcase.POOL)
        val crate = scene.named(FeatureShowcase.crateName(FeatureShowcase.CRATE_DENSITIES.first().first))
        val system = system(scene)
        camera.translation.set(pool.getComponent<Transform>()!!.translation).add(0f, 2f, 8f)
        scene.isRunning = true
        frame(system, scene)
        loaded.clear()

        events.publish(WaterEntered(pool, crate))
        frame(system, scene)
        val splash = splashes.single()
        assertTrue(splash.isPlaying && !splash.looping)
        assertEquals(crate.getComponent<Transform>()!!.worldMatrix.getTranslation(Vector3f()), splash.position)
        assertTrue(splash.gain > 0f)
        val played = File(loaded.single()).canonicalFile
        assertTrue(played in WaterAudio.DEFAULT_SPLASHES.map(::bundled), "not one of the pool's splashes: $played")
        verify(exactly = 0) { logger.log(match { it.startsWith("AudioSystem") }, LogLevel.WARN, any()) }
    }
}
