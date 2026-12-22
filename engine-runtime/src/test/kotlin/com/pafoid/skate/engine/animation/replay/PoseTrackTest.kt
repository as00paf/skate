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
import com.pafoid.skate.engine.ecs.replay.ReplaySettings
import com.pafoid.skate.engine.ecs.replay.addReplay
import com.pafoid.skate.engine.ecs.systems.AnimationSystem
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.utils.SkeletonMath
import com.sun.management.ThreadMXBean
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.lang.management.ManagementFactory
import kotlin.math.PI

class PoseTrackTest {

    private val settings = ReplaySettings(seconds = 1f, recordRate = 10f, entities = 8, movingEntities = 4)

    /** root(0) -> spine(1) -> an armature node without a bone slot -> head(2). */
    private fun character(name: String = "Hero"): GameObject {
        val root = Bone(0, "root", Matrix4f())
        val spine = Bone(1, "spine", Matrix4f().translation(0f, 1f, 0f))
        val node = Bone(-1, "armature", Matrix4f().translation(0f, 0.5f, 0f))
        val head = Bone(2, "head", Matrix4f().translation(0f, 0.25f, 0f))
        root.addChild(spine)
        spine.addChild(node)
        node.addChild(head)
        val go = GameObject(name)
        go.addComponent(Transform())
        go.addComponent(SkeletonComponent(SkeletonPose(Skeleton(root, 3))))
        return go
    }

    private val GameObject.skin: SkeletonComponent get() = getComponent<SkeletonComponent>()!!

    /** What an animator would leave: local transforms, then the globals and the palette from them. */
    private fun pose(go: GameObject, x: Float, spineYaw: Float, headScale: Float = 1f) {
        val skin = go.skin
        val locals = skin.pose.localTransforms
        locals[0].translation(x, 0f, 0f)
        locals[1].translation(0f, 1f, 0f).rotateY(spineYaw)
        locals[2].translation(0f, 0.25f, 0f).scale(headScale)
        SkeletonMath.buildSkinMatrices(skin.pose, skin.matrixPalette)
    }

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
        // A ragdoll writes the globals directly and leaves the locals behind.
        val globals = hero.skin.pose.globalTransforms
        globals[1].translation(0.3f, 0.8f, 0.1f).rotateZ(0.7f)
        globals[2].set(globals[1]).translate(0f, 0.75f, 0f).rotateX(-0.4f)
        val drawn = globals.map { Matrix4f(it) }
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
        val small =
            ReplaySettings(seconds = 0.5f, recordRate = 10f, entities = 8, movingEntities = 4, keyframeInterval = 2)
        val hero = character()
        val scene = scene(hero)
        val track = PoseTrack(characters = 1, bonesPerCharacter = 3)
        val buffer = ReplayBuffer(small, listOf(track))
        repeat(40) { f ->
            pose(hero, x = f.toFloat(), spineYaw = 0f)
            buffer.record(scene, f * 0.1)
        }

        assertTrue(buffer.firstFrame > 0, "the oldest frames were overwritten")
        assertEquals(39L, buffer.lastFrame)
        track.enterReplay(scene)
        track.apply(scene, buffer.firstFrame, buffer.firstFrame + 1, 0.5f)
        assertEquals(buffer.firstFrame + 0.5f, hero.skin.pose.localTransforms[0].getTranslation(Vector3f()).x, 1e-4f)
        track.apply(scene, 39, 39, 0f)
        assertEquals(39f, hero.skin.pose.localTransforms[0].getTranslation(Vector3f()).x, 1e-4f)
    }

    @Test
    fun PoseTrack_RecordingDoesNotAllocate() {
        val heroes = Array(4) { character("Hero$it") }
        val scene = scene(*heroes)
        val buffer = ReplayBuffer(settings, listOf(PoseTrack()))
        val threads = ManagementFactory.getThreadMXBean() as ThreadMXBean
        val id = Thread.currentThread().id
        var recorded = 0L
        fun frame(f: Int) {
            heroes.forEach { pose(it, x = f.toFloat(), spineYaw = f * 0.1f) }
            val before = threads.getThreadAllocatedBytes(id)
            buffer.record(scene, f / 10.0)
            recorded += threads.getThreadAllocatedBytes(id) - before
        }
        repeat(200) { frame(it) }
        recorded = 0
        for (f in 200 until 500) frame(f)
        val perFrame = recorded / 300

        assertTrue(perFrame < 64, "recording allocated $perFrame bytes per frame")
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
