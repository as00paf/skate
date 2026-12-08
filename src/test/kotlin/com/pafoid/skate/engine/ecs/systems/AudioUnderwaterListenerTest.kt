package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.audio.BusId
import com.pafoid.skate.engine.audio.FakeAudioBackend
import com.pafoid.skate.engine.audio.WaterAudioConfig
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AudioListener
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.ecs.components.ShoreMask
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.game.samples.FeatureShowcase
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** AUD-22 (GPL-29 §7.1): the listener (the camera) under water muffles every bus but UI, and surfacing clears it. */
class AudioUnderwaterListenerTest {

    private val logger = mockk<LoggerService>(relaxed = true)
    private val camera = Transform()
    private val cameraManager = mockk<CameraManager>(relaxed = true).also {
        every { it.camera } returns CameraComponent()
        every { it.transform } returns camera
    }
    private val transforms = TransformSystem()
    private val scene = Scene("underwater").apply { isRunning = true }
    private val system = AudioSystem(AudioEngine(logger, FakeAudioBackend().backend), logger, mockk<AssetsManager>(relaxed = true), cameraManager).also {
        it.waterAudio = WaterAudioConfig(enabled = false)
        it.init(scene)
    }
    private val mixer get() = system.audioEngine.mixer

    private fun frames(seconds: Float) = repeat((seconds * 60f).toInt() + 1) {
        scene.children.forEach { go -> go.getComponent<Transform>()?.let { transforms.updateTransform(it) } }
        transforms.updateTransform(camera)
        system.update(1f / 60f)
    }

    private fun cameraAt(x: Float, y: Float, z: Float) { camera.translation.set(x, y, z) }

    private fun assertMuffled(expected: Float) {
        for (id in listOf(BusId.MASTER, BusId.MUSIC, BusId.SFX)) assertEquals(expected, mixer.bus(id).effectiveLowPassGainHF, 1e-4f, "$id")
        assertEquals(1f, mixer.bus(BusId.UI).effectiveLowPassGainHF, 1e-6f, "UI")
    }

    @Test
    fun BoundedWater_TheCameraUnderIt_ReachesTheUnderwaterLowPassWithinTheFade_AndSurfacingRestores() {
        GameObject("Pool")
            .addComponent(Transform(Vector3f(0f, 2f, 0f)))
            .addComponent(WaterComponent(sizeX = 10f, sizeZ = 10f, depth = 3f).apply { waves.clear() })
            .also { scene.addChild(it) }
        cameraAt(1f, 4f, 1f)
        frames(0.1f)
        assertFalse(system.listenerUnderwater)
        assertMuffled(1f)

        cameraAt(1f, 1f, 1f)
        frames(0.2f) // the default fade
        assertTrue(system.listenerUnderwater)
        assertMuffled(0.12f)

        cameraAt(1f, 4f, 1f)
        frames(0.2f)
        assertFalse(system.listenerUnderwater)
        assertMuffled(1f)
    }

    @Test
    fun Ocean_TheCameraUnderTheSea_IsMuffled() {
        GameObject("Ocean").addComponent(OceanComponent(seaLevel = 0f, shoreMask = ShoreMask.NONE).apply { waves.clear() })
            .also { scene.addChild(it) }
        cameraAt(30f, -2f, -40f)
        frames(0.2f)
        assertTrue(system.listenerUnderwater)
        assertMuffled(0.12f)

        cameraAt(30f, 1f, -40f)
        frames(0.2f)
        assertMuffled(1f)
    }
}

/** AUD-22 manual test (docs/testing/AUD-22.md) headless: the Showcase camera (its listener) under the real pool is muffled. */
class AudioUnderwaterShowcaseTest {

    @Test
    fun TheCameraUnderTheShowcasePool_IsMuffled_AndAboveItIsNot() {
        val logger = mockk<LoggerService>(relaxed = true)
        val assets = mockk<AssetsManager>(relaxed = true).also {
            every { it.loadModel(any()) } returns `3dModel`(mesh = listOf(), skeleton = Skeleton(Bone(0, "root"), 1))
            every { it.loadAnimationSync(any()) } returns Animation("walking", emptyList(), 1f, "walking.fbx")
            every { it.getTexture(any()) } returns Texture()
        }
        val prefabs = PrefabsGenerator(mockk<Engine>(relaxed = true).also { every { it.assetsManager } returns assets })
            .apply { projectAssetsDir = "P\\Assets\\" }
        val scene = FeatureShowcase.populate(Scene(FeatureShowcase.SCENE_NAME), prefabs)
        val transforms = TransformSystem()
        scene.getAllChildren().forEach { go -> go.getComponent<Transform>()?.let { transforms.updateTransform(it) } }
        val pool = scene.getAllChildren().first { it.name == FeatureShowcase.POOL }
        val surface = pool.getComponent<Transform>()!!.worldMatrix.getTranslation(Vector3f())

        // The Showcase's listener: its free-fly "Camera" (an AudioListener), flown into the pool in Play
        val camera = scene.getAllChildren().first { it.getComponent<AudioListener>() != null }.getComponent<Transform>()!!
        val system = AudioSystem(AudioEngine(logger, FakeAudioBackend().backend), logger, assets, mockk(relaxed = true)).also { it.init(scene) }
        fun frames(y: Float) = repeat(13) {
            camera.translation.set(surface.x, y, surface.z)
            transforms.updateTransform(camera)
            system.update(1f / 60f)
        }

        frames(surface.y - FeatureShowcase.POOL_DEPTH / 2f)
        assertTrue(system.listenerUnderwater)
        assertEquals(0.12f, system.audioEngine.mixer.bus(BusId.SFX).effectiveLowPassGainHF, 1e-4f)

        frames(surface.y + 1f)
        assertFalse(system.listenerUnderwater)
        assertEquals(1f, system.audioEngine.mixer.bus(BusId.SFX).effectiveLowPassGainHF, 1e-6f)
    }
}
