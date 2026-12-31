package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.CursorMode
import com.pafoid.skate.engine.input.FakeInputBackend
import com.pafoid.skate.engine.input.InputProvider
import com.pafoid.skate.engine.input.KeyAction
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.templates.ParkourTemplate
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PlayerSceneCursorCaptureTest {

    private val assets = mockk<AssetsManager>(relaxed = true).also {
        val model = `3dModel`(mesh = listOf(), skeleton = Skeleton(Bone(0, "root"), 1))
        every { it.loadModel(any()) } returns model
        every { it.getModel(any()) } returns model
        every { it.loadAnimationSync(any(), any()) } answers { Animation("clip", emptyList(), 1f, firstArg()) }
        every { it.getTexture(any()) } returns Texture()
        every { it.getBundledTexture(any()) } returns Texture()
    }
    private val engine = mockk<Engine>(relaxed = true).also {
        every { it.assetsManager } returns assets
        every { it.sceneManager } returns mockk<SceneManager>(relaxed = true)
        every { it.logger } returns LoggerService()
    }
    private val prefabs = PrefabsGenerator(engine)

    private val backend = FakeInputBackend()
    private val provider = InputProvider(mockk<LoggerService>(relaxed = true), backend).also { it.attach() }
    private var active: CameraComponent? = null
    private val system = InputSystem(provider, EventSystem(), activeCamera = { active })

    private fun play(scene: Scene) {
        active = scene.children.firstNotNullOf { go -> go.getComponent<CameraComponent>()?.takeIf { it.isDefault } }
        scene.isRunning = true
        system.init(scene)
        frame()
    }

    private fun frame(esc: Boolean = false) {
        if (esc) backend.keys.orFail().keyCallback(0L, Keys.ESCAPE, 0, KeyAction.PRESS, 0)
        system.update(1f / 60f)
        provider.endFrame()
        if (esc) backend.keys.orFail().keyCallback(0L, Keys.ESCAPE, 0, KeyAction.RELEASE, 0)
    }

    private fun Scene.camera(name: String) = children.single { it.name == name }.requireComponent<CameraComponent>()

    @Test
    fun ParkourTemplate_PlayCapturesTheCursor_EscReleasesIt() {
        play(ParkourTemplate.course(prefabs, "course.kts"))
        assertEquals(CursorMode.CAPTURED, backend.cursor)
        frame(esc = true)
        assertEquals(CursorMode.NORMAL, backend.cursor)
    }

    @Test
    fun MainScene_ThirdAndFirstPersonCapture_TheSpotCameraReleases() {
        val scene = Scene("MainScene").apply { children.addAll(prefabs.spawnDefaultsSync()) }
        play(scene)
        assertEquals(CursorMode.CAPTURED, backend.cursor, "third-person camera on the skater")

        active = scene.camera(PrefabsGenerator.CAMERA_SPOT)
        frame()
        assertEquals(CursorMode.NORMAL, backend.cursor, "the spot camera follows nobody")

        active = scene.camera(PrefabsGenerator.CAMERA_FIRST_PERSON)
        frame()
        assertEquals(CursorMode.CAPTURED, backend.cursor)
    }
}
