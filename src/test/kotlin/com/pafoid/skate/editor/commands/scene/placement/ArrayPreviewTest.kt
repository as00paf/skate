package com.pafoid.skate.editor.commands.scene.placement

import com.pafoid.skate.editor.commands.scene.ArrayStep
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import org.joml.Vector3f
import kotlin.test.Test
import kotlin.test.assertEquals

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
}
