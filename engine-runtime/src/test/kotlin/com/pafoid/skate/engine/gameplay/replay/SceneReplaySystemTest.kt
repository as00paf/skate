package com.pafoid.skate.engine.gameplay.replay

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import org.joml.Matrix4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SceneReplaySystemTest {
    private val warnings = ArrayList<String>()
    private val system = SceneReplaySystem(activeCamera = { null }, warn = warnings::add)

    private fun play(memoryMb: Int, seconds: Float = 3f) {
        val scene = Scene("Crowd")
        scene.addComponent(ReplayComponent(seconds = seconds, poseMemoryMb = memoryMb))
        repeat(CHARACTERS) { scene.addChild(character("C$it")) }
        system.init(scene)
        repeat(FRAMES) { system.update(1f / 30f) }
    }

    private fun character(name: String): GameObject {
        val root = Bone(0, "root", Matrix4f())
        for (i in 1 until BONES) root.addChild(Bone(i, "bone$i", Matrix4f()))
        return GameObject(name).addComponent(Transform())
            .addComponent(SkeletonComponent(SkeletonPose(Skeleton(root, BONES))))
    }

    @Test
    fun ATwelveCharacterScene_KeepsTheAskedSeconds() {
        play(memoryMb = 128)
        val recorder = requireNotNull(system.recorder) { "no recorder" }
        assertTrue(recorder.keptSeconds >= 3.0, "kept ${recorder.keptSeconds} s")
        assertNull(recorder.limitedBy)
        assertEquals(emptyList<String>(), warnings)
    }

    @Test
    fun ASceneTooBigForItsMemory_KeepsLess_AndSaysHowMuchOncePerRecording() {
        play(memoryMb = 1)
        val recorder = requireNotNull(system.recorder) { "no recorder" }
        assertEquals("pose", recorder.limitedBy?.name)
        val warning = warnings.single()
        assertTrue(Regex("""only the last 0\.\d of 3\.0 s""").containsMatchIn(warning), warning)
        assertTrue("Character Memory (MB)" in warning && "now 1" in warning, warning)

        play(memoryMb = 1)
        assertEquals(2, warnings.size)
    }

    private companion object {
        const val CHARACTERS = 12
        const val BONES = 65
        const val FRAMES = 300
    }
}
