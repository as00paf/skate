package com.pafoid.skate.engine.ecs.replay

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.cos
import kotlin.math.sin

/**
 * A synthetic scene shaped like the Skate template's MainScene: a skate park of static props (ramps, rails, benches,
 * lights, some with child pieces), a skater with a board and attached parts, a follow camera, physics props that get
 * knocked around, and debris spawned and destroyed every second.
 */
class ReplaySkateSceneMemoryTest {

    private val scene = Scene("MainScene").apply { isRunning = true }
    private val skater = entity("Skater")
    private val camera = entity("Camera")
    private val props = List(PROPS) { entity("Prop$it", it.toFloat()) }
    private val debris = ArrayDeque<Pair<GameObject, Int>>()

    init {
        repeat(STATIC) { i ->
            val piece = entity("Static$i", i * 2f)
            if (i % 4 == 0) repeat(3) { entity("Static$i.$it", it.toFloat(), parent = piece) }
            scene.addChild(piece)
        }
        entity("Board", parent = skater)
        repeat(6) { entity("SkaterPart$it", parent = skater) }
        scene.addChild(skater)
        scene.addChild(camera)
        props.forEach { scene.addChild(it) }
    }

    private fun step(frame: Int) {
        val t = frame / FPS
        skater.transform.translation.set(cos(t) * 20f, 0f, sin(t) * 20f)
        skater.transform.setEulerDegrees(0f, frame * 0.5f, 0f)
        camera.transform.translation.set(cos(t) * 25f, 3f, sin(t) * 25f)
        props.forEachIndexed { i, prop -> if ((frame + i) % 3 == 0) prop.transform.translation.y = sin(t + i) }
        debris.forEach { (piece, _) -> piece.transform.translation.y -= 0.05f }
        if (frame % FPS.toInt() == 0) {
            repeat(DEBRIS_PER_SECOND) {
                val piece = entity("Debris$frame.$it", it.toFloat()).also { go -> go.isRuntimeOnly = true }
                scene.addChild(piece)
                debris.addLast(piece to frame)
            }
        }
        while (debris.isNotEmpty() && frame - debris.first().second > DEBRIS_LIFE_FRAMES) {
            debris.removeFirst().first.isDead = true
        }
    }

    @Test
    fun Replay_SixtySecondsOfASkateShapedSceneStayUnder64Megabytes() {
        val manager = SystemManager()
        manager.addSystem(GameObjectManager())
        manager.addSystem(TransformSystem())
        val recorder = manager.addReplay()
        manager.start()
        manager.loadScene(scene)

        val frames = (SECONDS * FPS).toInt()
        for (frame in 0 until frames) {
            step(frame)
            manager.update(1f / FPS)
        }

        val buffer = recorder.buffer
        val kept = buffer.endTime - buffer.startTime
        assertTrue(kept >= SECONDS - 1.0, "the buffer keeps $kept s of $SECONDS s")
        assertTrue(buffer.memoryBytes < 64L * 1024 * 1024, "replay buffer ${buffer.memoryBytes / (1024 * 1024)} MB")

        val playback = recorder.playback().also { it.playing = false }
        playback.seek(buffer.startTime + 10.0)
        scene.replay = playback
        manager.update(1f / FPS)
        val replayed = skater.transform.translation.x
        scene.replay = null
        manager.update(0f)
        val tenSeconds = (buffer.startTime + 10.0).toFloat()
        assertEquals(cos(tenSeconds - 1f / FPS) * 20f, replayed, 0.05f)
    }
}

private const val FPS = 60f
private const val SECONDS = 60
private const val STATIC = 600
private const val PROPS = 40
private const val DEBRIS_PER_SECOND = 8
private const val DEBRIS_LIFE_FRAMES = 180
