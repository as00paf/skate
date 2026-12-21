package com.pafoid.skate.editor.systems.playchanges

import com.pafoid.skate.editor.commands.objects.ComponentValues
import com.pafoid.skate.engine.ecs.ComponentRef
import com.pafoid.skate.engine.ecs.components.PointLightComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PlayChangesReviewTest {
    private val light = PointLightComponent()
    private val intensity = ComponentValues.fields(PointLightComponent::class.java).single { it.name == "intensity" }
    private fun row(play: Float) =
        PlayChange("Lamp", ComponentRef(light), "PointLightComponent", intensity, null, 1f, play)

    @Test
    fun PlayChangesReview_TakeRemovesOneRowOnce_TakeAllEmptiesTheList() {
        val review = PlayChangesReview()
        val a = row(2f)
        val b = row(2f)
        val c = row(3f)
        review.show(listOf(a, b, c))

        assertSame(b, review.take(b))
        assertEquals(listOf(a, c), review.rows, "an equal row is a different row")
        assertNull(review.take(b))
        assertEquals(listOf(a, c), review.takeAll())
        assertTrue(review.isEmpty)
    }
}
