package com.pafoid.skate.editor.commands.scene.placement

import com.pafoid.skate.editor.commands.scene.ArrayStep
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import org.joml.Matrix4f
import org.joml.Vector3f
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ArrayPreviewTest {
    @Test
    fun ArrayPreview_PlacesOneOutlinePerCopy_AtEachStep() {
        val scene = Scene("S")
        val go = GameObject("A").also { it.addComponent(Transform(Vector3f(1f, 0f, 0f))); scene.addChild(it) }

        val outlines = ArrayPreview().outlines(listOf(go), ArrayStep(3, Vector3f(2f, 0f, 0f)))

        assertEquals(3, outlines.size)
        assertEquals(listOf(3f, 5f, 7f), outlines.map { it.world.getTranslation(Vector3f()).x })
        assertEquals(1, scene.children.size, "nothing is created")
    }

    @Test
    fun ArrayPreview_StopsAtTheLimit() {
        val go = GameObject("A").also { it.addComponent(Transform()) }

        assertEquals(10, ArrayPreview().outlines(listOf(go), ArrayStep(1000, Vector3f(1f)), limit = 10).size)
    }

    @Test
    fun ArrayPreview_OutlineMatchesTheMatrixOfTheCopy() {
        val original = Transform(Vector3f(1f, 2f, 3f), Vector3f(2f, 1f, 0.5f), Vector3f(35f, 89.99f, -20f))
        val go = GameObject("A").also { it.addComponent(original) }
        val step = ArrayStep(2, Vector3f(2f, 0f, 0f), rotation = Vector3f(0f, 0.02f, 15f))

        val outlines = ArrayPreview().outlines(listOf(go), step)

        outlines.forEachIndexed { i, outline ->
            val copy = step.transformOf(original, i + 1)
            val expected = Matrix4f().translationRotateScale(copy.translation, copy.orientation, copy.scale)
            assertTrue(outline.world.equals(expected, 1e-6f))
        }
        assertEquals(2, outlines.size)
    }
}
