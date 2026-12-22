package com.pafoid.skate.templates

import com.pafoid.skate.editor.vcs.VcsAuthor
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.replay.ReplayPlayer
import com.pafoid.skate.engine.ecs.replay.isReplayIgnored
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.gameplay.replay.ReplayCameraMode
import com.pafoid.skate.engine.gameplay.replay.ReplayCameraSystem
import com.pafoid.skate.engine.gameplay.replay.ReplayComponent
import com.pafoid.skate.engine.gameplay.replay.SceneReplaySystem
import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.getComponent
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class MainSceneReplayTest {

    private val dir: File = Files.createTempDirectory("gpl115-main").toFile()
    private val serializer = Serializer()

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private class Push(private val skater: GameObject) : System() {
        override fun update(dt: Float) {
            skater.transform.translation.z += 0.1f
        }
    }

    private fun mainScene(): Scene {
        val creator = ProjectCreator(serializer, author = { VcsAuthor("Test", "test@example.com") })
        val settings = NewProjectSettings(SkateGameTemplate.ID, copyEngineDefaults = false)
        val projectDir = creator.prepare("P_Replay", dir, settings).getOrThrow()
        val rig = DiskSceneRig(projectDir)
        val ctx = TemplateContext(projectDir, "P_Replay", NewProjectSettings(SkateGameTemplate.ID))
        val files = ProjectFiles(serializer, projectDir)
        val prefabs = PrefabsGenerator(rig.engine)
        prefabs.projectAssetsDir = ctx.assetsDir.absolutePath + File.separator
        val main = files.inProject { SkateGameTemplate.buildScenes(ctx, prefabs) }
            .single { it.name == SkateGameTemplate.SCENE_NAME }
        val file = files.writeScene(ctx.scenesDir.also { it.mkdirs() }, main.name, main)
        return requireNotNull(serializer.decodeFile<Scene?>(FileKind.SCENE, file.readText())) { "scene did not decode" }
            .also { it.isRunning = true }
    }

    @Test
    fun mainScene_KeepsAMinuteOfReplay_AndItsHelpersStayOutOfIt() {
        val scene = mainScene()

        val replay = assertNotNull(scene.getComponent<ReplayComponent>(), "MainScene records replays")
        assertEquals(60f, replay.seconds)
        assertEquals(ReplayCameraMode.GAME, replay.camera)
        val helpers = scene.getAllChildren().filter { it.name == "SpawnPoint" || it.name.startsWith("CameraSpot_") }
        assertTrue(helpers.size >= 6, "spawn point and camera spots: ${helpers.map { it.name }}")
        val recorded = helpers.filterNot { it.isReplayIgnored }.map { it.name }
        assertTrue(recorded.isEmpty(), "not ignored: $recorded")
    }

    @Test
    fun mainScene_PlaysTheRecordedRunBack_ThroughTheGameCamera_AndResumesWhereItPaused() {
        val scene = mainScene()
        val skater = assertNotNull(scene.findFirstByName(SkateGameTemplate.SKATER_NAME))
        val camera = assertNotNull(scene.findFirstByName(PrefabsGenerator.CAMERA_THIRD_PERSON))
        val recording = SceneReplaySystem { camera }
        val cameras = ReplayCameraSystem()
        val manager = SystemManager()
        listOf(Push(skater), TransformSystem(), recording, ReplayPlayer(), cameras).forEach(manager::addSystem)
        manager.start()
        manager.loadScene(scene)
        val start = skater.transform.translation.z
        repeat(60) { manager.update(1f / 60f) }
        val live = skater.transform.translation.z
        val liveCamera = Transform().also { it.copyFrom(camera.transform) }
        val recorder = assertNotNull(recording.recorder)
        assertTrue(recorder.buffer.memoryBytes < 64L * 1024 * 1024, "buffer ${recorder.buffer.memoryBytes} B")

        manager.paused = true
        val playback = assertNotNull(recording.playback())
        scene.replay = playback
        manager.update(1f / 60f)
        val replayed = skater.transform.translation.z
        assertTrue(replayed < start + 1f, "replay starts near the start, at $replayed")
        assertEquals(ReplayCameraMode.GAME, cameras.mode)

        playback.seek(playback.endTime)
        manager.update(0f)
        assertEquals(live, skater.transform.translation.z, 0.11f)

        scene.replay = null
        manager.update(1f / 60f)
        assertEquals(live, skater.transform.translation.z, 1e-4f)
        assertEquals(liveCamera.translation, camera.transform.translation)
    }
}

private val GameObject.transform: Transform
    get() = requireNotNull(getComponent<Transform>()) { "$name has no Transform" }
