package com.pafoid.skate.engine.render.marks

import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SurfaceMarksSceneTest {
    private val serializer = Serializer()

    private fun darkSegments(scene: Scene): Int {
        val ring = scene.surfaceMarks.ring(MarkKind.SKID)
        ring.dropRemovedOwners()
        return (0 until ring.segmentCount).count {
            ring.vertices[it * SurfaceMarkVertices.FLOATS_PER_SEGMENT + SurfaceMarkVertices.DARKNESS_OFFSET] > 0f
        }
    }

    private fun lay(strip: MarkStrip, from: Int, to: Int) {
        for (i in from..to) strip.add(Vector3f(0f, 0f, -i.toFloat()), Vector3f(0f, 1f, 0f), 0.5f)
    }

    @Test
    fun Marks_OfAnOwner_GoWhenItOrItsParentLeavesTheScene() {
        val removals = listOf<(Scene, GameObject) -> Unit>(
            { scene, parent -> scene.removeChild(parent) },
            { _, parent -> parent.removeChild(parent.children.single()) },
        )
        for (remove in removals) {
            val scene = Scene("s")
            val parent = GameObject("track").also(scene::addChild)
            val ramp = GameObject("ramp").also(parent::addChild)
            val onRamp = scene.surfaceMarks.strip(0.2f, ramp)
            lay(onRamp, 0, 3)
            lay(scene.surfaceMarks.strip(0.2f), 0, 2)
            assertEquals(5, darkSegments(scene))

            remove(scene, parent)
            assertEquals(2, darkSegments(scene))
            onRamp.end()
            assertEquals(2, darkSegments(scene))
        }
    }

    @Test
    fun SkidBudget_Is2000() {
        val scene = Scene("s")
        lay(scene.surfaceMarks.strip(0.2f), 0, 2100)
        assertEquals(2000, scene.surfaceMarks.segmentCount(MarkKind.SKID))
    }

    @Test
    fun Marks_AreNeitherSavedNorInTheSceneStopRestores() {
        val scene = Scene("s")
        val saved = serializer.encodeFile(FileKind.SCENE, scene)
        val beforePlay = ScenePlaySnapshot.capture(scene, serializer)
        val strip = scene.surfaceMarks.strip(0.2f)
        for (i in 0..3) strip.add(Vector3f(0f, 0f, -i.toFloat()), Vector3f(0f, 1f, 0f), 0.5f)
        assertEquals(3, scene.surfaceMarks.segmentCount(MarkKind.SKID))

        assertEquals(saved, serializer.encodeFile(FileKind.SCENE, scene))
        assertEquals(0, beforePlay.decode(serializer).surfaceMarks.segmentCount(MarkKind.SKID))
    }
}
