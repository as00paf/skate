package com.pafoid.skate.engine.gameplay.replay

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.replay.ReplayIgnored
import com.pafoid.skate.engine.ecs.replay.ReplayPlayer
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ReplayCameraSystemTest {

    private class Mover(
        private val skater: GameObject,
        private val camera: GameObject,
        private val helper: GameObject,
    ) : System() {
        override fun update(dt: Float) {
            skater.transform.translation.x += 1f
            helper.transform.translation.x += 1f
            camera.transform.translation.set(skater.transform.translation).add(0f, 2f, -4f)
            camera.lens.fov += 0.5f
        }
    }

    private val input = ReplayCameraInput()
    private val skater = GameObject("Skater").addComponent(Transform())
    private val camera = GameObject("Camera").addComponent(Transform(Vector3f(0f, 2f, -4f)))
        .addComponent(CameraComponent(fov = 60f))
    private val helper = GameObject("SpawnPoint").addComponent(Transform()).addComponent(ReplayIgnored())
    private val scene = Scene("S").apply {
        isRunning = true
        addComponent(ReplayComponent(seconds = 2f, recordRate = 60f, targetName = "Skater"))
        addChild(skater)
        addChild(camera)
        addChild(helper)
    }
    private val manager = SystemManager()
    private val recording = SceneReplaySystem(activeCamera = { camera })
    private val cameras = ReplayCameraSystem({ out ->
        out.mouseLook.set(input.mouseLook)
        out.move.set(input.move)
        out.cycle = input.cycle
        out.toggle = input.toggle
    }, { recording.playback() })

    init {
        listOf(Mover(skater, camera, helper), TransformSystem(), recording, ReplayPlayer(), cameras)
            .forEach(manager::addSystem)
        manager.start()
        manager.loadScene(scene)
    }

    private fun frames(n: Int) = repeat(n) { manager.update(1f / 60f) }

    private fun enterReplay() {
        frames(30)
        manager.paused = true
        scene.replay = requireNotNull(recording.playback()) { "nothing recorded" }
        frames(1)
    }

    @Test
    fun GameCamera_ShowsTheRecordedCameraAndLens_LeavingRestoresTheLiveOne() {
        enterReplay()

        assertTrue(skater.transform.translation.x < 3f, "skater replayed at ${skater.transform.translation.x}")
        assertEquals(skater.transform.translation.x, camera.worldPosition.x, 1f)
        assertTrue(camera.lens.fov < 62f, "recorded lens, got ${camera.lens.fov}")

        scene.replay = null
        frames(1)

        assertEquals(30f, camera.transform.translation.x, 1e-4f)
        assertEquals(75f, camera.lens.fov, 1e-4f)
    }

    @Test
    fun ReplayIgnoredHelpers_AreNotRecordedOrMoved() {
        enterReplay()

        assertEquals(30f, helper.transform.translation.x, 1e-4f)
        val buffer = requireNotNull(recording.recorder) { "no recorder" }.buffer
        assertEquals(-1, buffer.entities.find(helper.guid))
        assertTrue(buffer.entities.find(skater.guid) >= 0)
    }

    @Test
    fun CycleSwitchesToFollow_WhichFilmsTheTargetFromBehindWithTheLiveLens() {
        enterReplay()
        assertEquals(ReplayCameraMode.GAME, cameras.mode)

        input.cycle = true
        frames(1)
        input.cycle = false

        assertEquals(ReplayCameraMode.FOLLOW, cameras.mode)
        val pivot = Vector3f(skater.worldPosition).add(0f, 1.4f, 0f)
        assertEquals(4.5f, camera.worldPosition.distance(pivot), 1e-2f)
        assertTrue(camera.worldPosition.z < skater.worldPosition.z, "behind a skater facing +Z")
        assertEquals(75f, camera.lens.fov, 1e-4f)
    }

    @Test
    fun FreeCamera_FliesWithTheInput_ANewReplayStartsAtTheSceneCamera() {
        enterReplay()
        cameras.select(ReplayCameraMode.FREE)
        frames(1)
        val start = Vector3f(camera.worldPosition)

        input.move.set(0f, 0f, 1f)
        frames(10)

        assertTrue(camera.worldPosition.distance(start) > 0.5f, "free camera stayed at $start")
        scene.replay = null
        frames(1)
        scene.replay = requireNotNull(recording.playback()) { "nothing recorded" }
        frames(1)
        assertEquals(ReplayCameraMode.GAME, cameras.mode)
    }

    @Test
    fun Toggle_EntersTheReplayDuringPlay_AndLeavesIt() {
        frames(30)

        input.toggle = true
        frames(1)
        input.toggle = false
        frames(1)

        assertTrue(scene.replay != null && manager.isReplayMode)
        val x = skater.transform.translation.x
        assertTrue(x < 3f, "replay plays from the start, at $x")

        input.toggle = true
        frames(1)
        input.toggle = false
        frames(1)

        assertNull(scene.replay)
        assertEquals(32f, camera.transform.translation.x, 1e-4f)
    }

    @Test
    fun SceneWithoutReplayComponent_RecordsNothing() {
        val plain = Scene("Plain").apply { isRunning = true; addChild(GameObject("A").addComponent(Transform())) }
        manager.loadScene(plain)
        frames(5)

        assertNull(recording.recorder)
        assertNull(recording.playback())
    }
}

private val GameObject.transform: Transform
    get() = requireNotNull(getComponent<Transform>()) { "$name has no Transform" }

private val GameObject.lens: CameraComponent
    get() = requireNotNull(getComponent<CameraComponent>()) { "$name has no CameraComponent" }
