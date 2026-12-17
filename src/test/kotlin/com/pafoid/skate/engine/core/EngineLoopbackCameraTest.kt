package com.pafoid.skate.engine.core

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getAllComponents
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.net.LoopbackPredictionComponent
import com.pafoid.skate.templates.showcase.FeatureShowcase
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * The engine hands the active camera to LoopbackPredictionSystem, so the Showcase Netcode demo (a server and
 * two clients in one process) runs only while the camera is within its Active Radius. Runs the real [Engine] wiring
 * headless, as `scene.run` does, the manual steps' equivalent.
 */
class EngineLoopbackCameraTest {
    private val engine = Engine(referenceOnlyAssets = true).apply {
        logger.consoleSink = { _, _ -> }
        startHeadless()
    }
    private val scene: Scene = FeatureShowcase.populate(
        Scene(FeatureShowcase.SCENE_NAME),
        engine.prefabsGenerator.apply { projectAssetsDir = "P" + File.separator + "Assets" + File.separator },
    )
    private val session = scene.children.single { it.name == "[Netcode] Session" }
    private val demo = session.getComponent<LoopbackPredictionComponent>()!!
    private val camera: GameObject = scene.getAllComponents<CameraComponent>().first { it.isDefault }.gameObject!!
    private val netcode = FeatureShowcase.AREAS.single { it.key == "netcode" }.center
    private val lights = FeatureShowcase.AREAS.single { it.key == "lights" }.center

    @AfterEach
    fun cleanup() = engine.destroy()

    private fun play(cameraAt: Vector3f, frames: Int = PLAY_FRAMES): Float {
        camera.getComponent<Transform>()!!.translation.set(cameraAt).add(0f, CAMERA_HEIGHT, 0f)
        var largestError = 0f
        repeat(frames) {
            engine.update(DT)
            largestError = maxOf(largestError, demo.predictionError, demo.interpolationLag)
        }
        return largestError
    }

    private fun start() {
        engine.sceneManager.openScene(scene)
        engine.runtimePlaying = true
        val active = engine.cameraManager.transform
        assertTrue(active === camera.getComponent<Transform>(), "the scene's default camera is active")
    }

    @Test
    fun CameraAtTheStation_RunsTheDemo() {
        start()
        assertTrue(play(netcode) > 0f, "the readouts change while the camera is at the Netcode station")
        assertNotNull(demo.session)
    }

    @Test
    fun CameraBeyondTheActiveRadius_IdlesTheDemo_AndItRestartsOnReturn() {
        start()
        play(netcode)
        assertNotNull(demo.session, "running at the station")

        assertTrue(netcode.distance(lights) > demo.activeRadius, "Lights is beyond the Active Radius")
        play(lights, frames = 2)
        assertNull(demo.session, "the session stops once the camera is far away")
        assertEquals(0f, play(lights), "the readouts stay at 0 while the camera is far away")
        assertNull(demo.session)

        assertTrue(play(netcode) > 0f, "the session restarts when the camera comes back")
    }

    @Test
    fun ActiveRadiusZero_RunsAtAnyDistance() {
        demo.activeRadius = 0f
        start()
        assertTrue(play(lights) > 0f, "radius 0 runs the demo with the camera far away")
        assertNotNull(demo.session)
    }

    private companion object {
        const val DT = 1f / 60f
        const val PLAY_FRAMES = 180
        const val CAMERA_HEIGHT = 3f
    }
}
