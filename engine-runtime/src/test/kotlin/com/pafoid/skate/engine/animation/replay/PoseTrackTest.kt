package com.pafoid.skate.engine.animation.replay

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.replay.ReplayBuffer
import com.pafoid.skate.engine.ecs.replay.ReplayIgnored
import com.pafoid.skate.engine.ecs.replay.ReplayRecorder
import com.pafoid.skate.engine.ecs.replay.ReplaySettings
import com.pafoid.skate.engine.ecs.replay.addReplay
import com.pafoid.skate.engine.ecs.systems.AnimationSystem
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.utils.SkeletonMath
import com.pafoid.skate.engine.utils.assertAllocatesLessThanInFreshJvm
import com.pafoid.skate.engine.utils.printAllocatedBytesPerFrame
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI

class PoseTrackTest {

    private val settings = ReplaySettings(seconds = 1f, recordRate = 10f, entities = 8, movingEntities = 4)

    private fun scene(vararg objects: GameObject) = Scene("Replay").apply { objects.forEach { addChild(it) } }

    private fun assertMatrix(expected: Matrix4f, actual: Matrix4f, label: String) {
        assertTrue(expected.equals(actual, 1e-4f), "$label: expected\n$expected\nactual\n$actual")
    }

    @Test
    fun PoseTrack_RoundTripRestoresEachFramePoseAndInterpolatesBetween() {
        val hero = character()
        val scene = scene(hero)
        val track = PoseTrack()
        val buffer = ReplayBuffer(settings, listOf(track))
        pose(hero, x = 0f, spineYaw = 0f)
        val frame0 = hero.skin.pose.localTransforms.map { Matrix4f(it) }
        buffer.record(scene, 0.0)
        pose(hero, x = 2f, spineYaw = (PI / 2).toFloat(), headScale = 3f)
        val frame1 = hero.skin.pose.localTransforms.map { Matrix4f(it) }
        val globals1 = hero.skin.pose.globalTransforms.map { Matrix4f(it) }
        buffer.record(scene, 0.1)
        pose(hero, x = -5f, spineYaw = 1f)

        track.enterReplay(scene)
        track.apply(scene, 0, 1, 0f)
        frame0.forEachIndexed { i, m -> assertMatrix(m, hero.skin.pose.localTransforms[i], "frame 0 bone $i") }
        val version = hero.skin.paletteVersion
        track.apply(scene, 0, 1, 1f)
        frame1.forEachIndexed { i, m -> assertMatrix(m, hero.skin.pose.localTransforms[i], "frame 1 bone $i") }
        globals1.forEachIndexed { i, m -> assertMatrix(m, hero.skin.pose.globalTransforms[i], "frame 1 global $i") }
        assertTrue(hero.skin.paletteVersion > version, "apply rebuilds the palette")

        track.apply(scene, 0, 1, 0.5f)
        val locals = hero.skin.pose.localTransforms
        assertEquals(1f, locals[0].getTranslation(Vector3f()).x, 1e-5f)
        assertEquals(2f, locals[2].getScale(Vector3f()).x, 1e-4f)
        val spine = locals[1].getNormalizedRotation(Quaternionf())
        val angle = spine.difference(Quaternionf().rotateY((PI / 4).toFloat())).angle()
        assertTrue(angle < 1e-3f, "spine rotation off by $angle rad")
    }

    @Test
    fun PoseTrack_CapturesRagdollGlobalsAsLocals() {
        val hero = character()
        val scene = scene(hero)
        val track = PoseTrack()
        val buffer = ReplayBuffer(settings, listOf(track))
        pose(hero, x = 0f, spineYaw = 0f)
        val ragdollGlobals = hero.skin.pose.globalTransforms
        ragdollGlobals[1].translation(0.3f, 0.8f, 0.1f).rotateZ(0.7f)
        ragdollGlobals[2].set(ragdollGlobals[1]).translate(0f, 0.75f, 0f).rotateX(-0.4f)
        val drawn = ragdollGlobals.map { Matrix4f(it) }
        buffer.record(scene, 0.0)
        pose(hero, x = 4f, spineYaw = 2f)

        track.enterReplay(scene)
        track.apply(scene, 0, 0, 0f)

        drawn.forEachIndexed { i, m -> assertMatrix(m, hero.skin.pose.globalTransforms[i], "global $i") }
    }

    @Test
    fun PoseTrack_ExitReplayRestoresTheLivePose() {
        val hero = character()
        val scene = scene(hero)
        val track = PoseTrack()
        val buffer = ReplayBuffer(settings, listOf(track))
        pose(hero, x = 0f, spineYaw = 0f)
        buffer.record(scene, 0.0)
        pose(hero, x = 7f, spineYaw = 1.2f)
        val liveLocals = hero.skin.pose.localTransforms.map { Matrix4f(it) }
        val livePalette = hero.skin.matrixPalette.map { Matrix4f(it) }

        track.enterReplay(scene)
        track.apply(scene, 0, 0, 0f)
        track.exitReplay(scene)

        liveLocals.forEachIndexed { i, m -> assertMatrix(m, hero.skin.pose.localTransforms[i], "local $i") }
        livePalette.forEachIndexed { i, m -> assertMatrix(m, hero.skin.matrixPalette[i], "palette $i") }
    }

    @Test
    fun PoseTrack_CharactersAppearingBetweenFramesUseTheirOnlyRecord() {
        val hero = character("Hero")
        val rival = character("Rival")
        val scene = scene(hero)
        val track = PoseTrack()
        val buffer = ReplayBuffer(settings, listOf(track))
        pose(hero, x = 0f, spineYaw = 0f)
        buffer.record(scene, 0.0)
        scene.addChild(rival)
        pose(hero, x = 2f, spineYaw = 0f)
        pose(rival, x = 9f, spineYaw = 0f)
        buffer.record(scene, 0.1)
        pose(rival, x = 0f, spineYaw = 0f)

        track.enterReplay(scene)
        track.apply(scene, 0, 1, 0.5f)

        assertEquals(1f, hero.skin.pose.localTransforms[0].getTranslation(Vector3f()).x, 1e-5f)
        assertEquals(9f, rival.skin.pose.localTransforms[0].getTranslation(Vector3f()).x, 1e-5f)
    }

    @Test
    fun PoseTrack_RingWrapDropsOldestFramesAndKeepsTheNewest() {
        val long = ReplaySettings(seconds = 30f, recordRate = 30f, entities = 32, movingEntities = 4)
        val crowd = List(12) { character("Hero$it", bones = 65) }
        val hero = crowd.first()
        val scene = scene(*crowd.toTypedArray())
        val track = PoseTrack(limitBytes = 1024L * 1024L)
        val buffer = ReplayBuffer(long, listOf(track))
        repeat(200) { f ->
            pose(hero, x = f.toFloat(), spineYaw = 0f)
            buffer.record(scene, f / 30.0)
        }

        assertTrue(track.memoryBytes < 1200L * 1024L, "${track.memoryBytes} B")
        assertTrue(buffer.frameCount in 24..33, "1 MB holds about 32 frames, kept ${buffer.frameCount}")
        assertEquals(199L, buffer.lastFrame)
        track.enterReplay(scene)
        track.apply(scene, buffer.firstFrame, buffer.firstFrame + 1, 0.5f)
        assertEquals(buffer.firstFrame + 0.5f, hero.skin.pose.localTransforms[0].getTranslation(Vector3f()).x, 1e-4f)
        track.apply(scene, 199, 199, 0f)
        assertEquals(199f, hero.skin.pose.localTransforms[0].getTranslation(Vector3f()).x, 1e-4f)
    }

    @Test
    fun PoseTrack_TwelveCharactersKeepTheAskedTime_AlsoWhenTheySpawnWhileRecording() {
        for (atStart in listOf(12, 2)) {
            val asked = ReplaySettings(seconds = 10f, recordRate = 30f, entities = 32, movingEntities = 4)
            val crowd = List(12) { character("Hero$it", bones = 65) }
            val scene = scene(*crowd.take(atStart).toTypedArray())
            val recorder = ReplayRecorder(asked, listOf(PoseTrack())).also { it.init(scene) }
            repeat(900) { f ->
                if (f == 100) crowd.drop(atStart).forEach(scene::addChild)
                pose(crowd.last(), x = f.toFloat(), spineYaw = 0f)
                recorder.update(1f / 30f)
            }

            assertTrue(recorder.keptSeconds >= 10.0, "$atStart at the start: kept ${recorder.keptSeconds} s")
            assertNull(recorder.limitedBy)
            val track = recorder.buffer.tracks.single()
            assertTrue(track.memoryBytes < 16L * 1024 * 1024, "${track.memoryBytes} B")
        }
    }

    @Test
    fun PoseTrack_LeavesReplayIgnoredCharactersOut() {
        val hero = character().also { it.addComponent(ReplayIgnored()) }
        val scene = scene(hero)
        val track = PoseTrack()
        val buffer = ReplayBuffer(settings, listOf(track))
        pose(hero, x = 1f, spineYaw = 0f)
        buffer.record(scene, 0.0)
        pose(hero, x = 5f, spineYaw = 0f)

        track.enterReplay(scene)
        track.apply(scene, 0, 0, 0f)

        assertEquals(5f, hero.skin.pose.localTransforms[0].getTranslation(Vector3f()).x, 1e-5f)
        assertEquals(-1, buffer.entities.find(hero.guid))
    }

    @Test
    fun PoseTrack_RecordingDoesNotAllocate() {
        assertAllocatesLessThanInFreshJvm(64, PoseTrackAllocationProbe::class.java)
    }

    @Test
    fun PoseTrack_SixtyFiveBoneCharacterCostsAbout2Point6KilobytesPerFrame() {
        val bytes = poseBytesPerCharacterFrame(65)
        println("pose track: $bytes bytes per 65-bone character per frame")
        assertEquals(2616, bytes)
    }

    /** Stands in for the animator: poses the hero every update, and must not run in replay mode. */
    private class Posing(val pose: (Int) -> Unit) : System() {
        var frame = 0
        override fun update(dt: Float) = pose(frame++)
    }

    @Test
    fun ReplayMode_AppliesRecordedPoseWithoutTheAnimator() {
        assertFalse(AnimationSystem().runsInReplay, "the animation system pauses in replay mode")
        val hero = character()
        val scene = scene(hero).apply { isRunning = true }
        val manager = SystemManager()
        val posing = Posing { f -> pose(hero, x = f.toFloat(), spineYaw = 0f) }
        manager.addSystem(posing)
        val replaySettings = ReplaySettings(seconds = 2f, recordRate = 60f, entities = 8, movingEntities = 4)
        val recorder = manager.addReplay(replaySettings, replayTracksWithPose(replaySettings))
        manager.start()
        manager.loadScene(scene)
        repeat(20) { manager.update(1f / 60f) }
        val liveX = hero.skin.pose.localTransforms[0].getTranslation(Vector3f()).x

        val playback = recorder.playback().also { it.playing = false }
        scene.replay = playback
        manager.update(1f / 60f)
        val posed = posing.frame
        assertEquals(0f, hero.skin.pose.localTransforms[0].getTranslation(Vector3f()).x, 1e-4f)
        playback.seek(playback.endTime)
        manager.update(1f / 60f)
        assertEquals(posed, posing.frame, "the posing system did not run in replay mode")
        assertEquals(19f, hero.skin.pose.localTransforms[0].getTranslation(Vector3f()).x, 1e-4f)

        scene.replay = null
        manager.update(0f)
        assertEquals(posed + 1, posing.frame)
        assertTrue(liveX >= 19f)
    }
}

/** root(0) -> spine(1) -> an armature node without a bone slot -> head(2). */
private fun character(name: String = "Hero", bones: Int = 3): GameObject {
    val root = Bone(0, "root", Matrix4f())
    val spine = Bone(1, "spine", Matrix4f().translation(0f, 1f, 0f))
    val node = Bone(-1, "armature", Matrix4f().translation(0f, 0.5f, 0f))
    val head = Bone(2, "head", Matrix4f().translation(0f, 0.25f, 0f))
    root.addChild(spine)
    spine.addChild(node)
    node.addChild(head)
    for (i in 3 until bones) head.addChild(Bone(i, "bone$i", Matrix4f()))
    val go = GameObject(name)
    go.addComponent(Transform())
    go.addComponent(SkeletonComponent(SkeletonPose(Skeleton(root, bones))))
    return go
}

private val GameObject.skin: SkeletonComponent
    get() = checkNotNull(getComponent<SkeletonComponent>()) { "$name has no skin" }

/** What an animator would leave: local transforms, then the globals and the palette from them. */
private fun pose(go: GameObject, x: Float, spineYaw: Float, headScale: Float = 1f) {
    val skin = go.skin
    val locals = skin.pose.localTransforms
    locals[0].translation(x, 0f, 0f)
    locals[1].translation(0f, 1f, 0f).rotateY(spineYaw)
    locals[2].translation(0f, 0.25f, 0f).scale(headScale)
    SkeletonMath.buildSkinMatrices(skin.pose, skin.matrixPalette)
}

object PoseTrackAllocationProbe {
    @JvmStatic
    fun main(args: Array<String>) {
        val heroes = Array(12) { character("Hero$it", bones = 65) }
        val scene = Scene("Replay").apply { heroes.forEach { addChild(it) } }
        val settings = ReplaySettings(seconds = 1f, recordRate = 10f, entities = 8, movingEntities = 4)
        val buffer = ReplayBuffer(settings, listOf(PoseTrack()))
        printAllocatedBytesPerFrame(
            warmUpFrames = 200,
            change = { f -> heroes.forEach { pose(it, x = f.toFloat(), spineYaw = f * 0.1f) } },
            record = { f -> buffer.record(scene, f / 10.0) },
        )
    }
}
