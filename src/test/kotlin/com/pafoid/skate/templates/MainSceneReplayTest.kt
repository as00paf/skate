package com.pafoid.skate.templates

import com.pafoid.skate.editor.vcs.VcsAuthor
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.audio.replay.AudioReplaySource
import com.pafoid.skate.engine.audio.replay.AudioReplayTrack
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.replay.ReplayPlayer
import com.pafoid.skate.engine.ecs.replay.isReplayIgnored
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.gameplay.replay.ReplayCameraMode
import com.pafoid.skate.engine.gameplay.replay.ReplayCameraSystem
import com.pafoid.skate.engine.gameplay.replay.ReplayComponent
import com.pafoid.skate.engine.gameplay.replay.ReplayOptions
import com.pafoid.skate.engine.gameplay.replay.SceneReplaySystem
import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.removeComponent
import com.pafoid.skate.engine.render.replay.ReplayExportRequest
import com.pafoid.skate.engine.render.video.VideoEncoder
import com.pafoid.skate.engine.ui.PauseMenu
import com.pafoid.skate.engine.ui.PauseMenuSystem
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.replay.ReplayPass
import com.pafoid.skate.engine.ui.replay.ReplayScreenSources
import com.pafoid.skate.engine.ui.replay.ReplayScreenSystem
import com.pafoid.skate.engine.ui.replay.ReplayVideoExport
import com.pafoid.skate.engine.ui.replay.ReplayVideoPasses
import com.pafoid.skate.engine.utils.SkeletonMath
import org.joml.Matrix4f
import org.joml.Quaternionf
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MainSceneReplayTest {

    private val dir: File = Files.createTempDirectory("gpl115-main").toFile()
    private val serializer = Serializer()

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private class Ride(private val skater: GameObject, private val skin: SkeletonComponent) : System() {
        var frame = 0
        val ollieSounding: Boolean get() = frame in OLLIE_FRAMES

        override fun update(dt: Float) {
            frame++
            skater.transform.translation.z += 0.1f
            skin.pose.localTransforms[1].translation(0f, 1f, 0f).rotateY(frame * SPINE_TURN)
            SkeletonMath.buildSkinMatrices(skin.pose, skin.matrixPalette)
        }
    }

    private fun skeleton(skater: GameObject): SkeletonComponent {
        val root = Bone(0, "root", Matrix4f())
        root.addChild(Bone(1, "spine", Matrix4f().translation(0f, 1f, 0f)))
        skater.removeComponent<SkeletonComponent>()
        return SkeletonComponent(SkeletonPose(Skeleton(root, 2))).also { skater.addComponent(it) }
    }

    private fun spineYaw(skin: SkeletonComponent): Float =
        skin.pose.localTransforms[1].getNormalizedRotation(Quaternionf()).angle()

    @Test
    fun mainScene_ReplayMovesTheSkatersBones_AndReplaysTheOllieSound() {
        val scene = mainScene()
        val skater = assertNotNull(scene.findFirstByName(SkateGameTemplate.SKATER_NAME))
        val camera = assertNotNull(scene.findFirstByName(PrefabsGenerator.CAMERA_THIRD_PERSON))
        val skin = skeleton(skater)
        val ride = Ride(skater, skin)
        val audio = AudioReplayTrack(AudioReplaySource { frame, entityIndex ->
            if (ride.ollieSounding) frame.add()?.apply { id = 7; clip = OLLIE_CLIP; entity = entityIndex(skater) }
        }, maxVoices = 8)
        val recording = SceneReplaySystem({ camera }, { listOf(audio) })
        val manager = SystemManager()
        listOf(ride, TransformSystem(), recording, ReplayPlayer()).forEach(manager::addSystem)
        manager.start()
        manager.loadScene(scene)
        repeat(60) { manager.update(1f / 60f) }
        val liveYaw = spineYaw(skin)

        manager.paused = true
        val playback = assertNotNull(recording.playback())
        scene.replay = playback
        manager.update(0f)
        playback.seek(0.1)
        manager.update(0f)
        assertEquals(6 * SPINE_TURN, spineYaw(skin), 0.06f, "the spine replays its early pose, not the live $liveYaw")
        assertNull(audio.current.find(7), "no ollie sound yet")

        playback.seek(0.4)
        manager.update(0f)
        val ollie = assertNotNull(audio.current.find(7), "the ollie sound replays")
        assertEquals(OLLIE_CLIP, ollie.clip)
        assertEquals(recording.recorder?.buffer?.entities?.find(skater.guid), ollie.entity)

        playback.seek(0.7)
        manager.update(0f)
        assertNull(audio.current.find(7), "the ollie sound ended")

        scene.replay = null
        manager.update(0f)
        assertEquals(liveYaw, spineYaw(skin), 1e-4f)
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
        assertEquals(60f, replay.settings(ReplayOptions()).seconds)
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
        val recording = SceneReplaySystem(activeCamera = { camera })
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

    @Test
    fun mainScene_PauseMenuOpensTheReplayScreen() {
        val scene = mainScene()
        TemplateScreens.addTo(scene, SkateGameTemplate.screens)
        val recording = SceneReplaySystem(activeCamera = { null })
        val pause = PauseMenuSystem(setFrozen = {})
        val video = ReplayVideoExport(NoVideoPasses, { true }, { _, e -> throw e })
        val screen = ReplayScreenSystem(pause, video, ReplayScreenSources({ recording }, { null }))
        pause.replay = screen
        val manager = SystemManager()
        listOf(TransformSystem(), recording, pause, screen).forEach(manager::addSystem)
        manager.start()
        manager.loadScene(scene)
        repeat(3) { manager.update(1f / 60f) }

        pause.open()
        val menu = assertNotNull(pause.menu)
        val row = assertNotNull(PauseMenu.find(menu, PauseMenu.REPLAY), "MainScene's pause menu has a Replay row")
        assertNotNull(row.getComponent<UIButtonComponent>()?.onClick).invoke()

        assertTrue(screen.isOpen)
        assertNotNull(scene.replay)
        video.close()
    }

    private object NoVideoPasses : ReplayVideoPasses {
        override val isAvailable = false
        override fun encoder(): VideoEncoder = error("no video here")
        override fun sound(request: ReplayExportRequest, wav: File): ReplayPass? = null
        override fun video(request: ReplayExportRequest, encoder: VideoEncoder): ReplayPass = error("no video here")
    }
}

private const val SPINE_TURN = 0.05f
private const val OLLIE_CLIP = "Sounds/Skate/ollie_01.wav"
private val OLLIE_FRAMES = 20..29

private val GameObject.transform: Transform
    get() = requireNotNull(getComponent<Transform>()) { "$name has no Transform" }
