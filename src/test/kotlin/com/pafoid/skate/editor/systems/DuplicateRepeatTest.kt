package com.pafoid.skate.editor.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class DuplicateRepeatTest {
    private val scene = Scene("S")
    private fun obj(name: String, x: Float) = GameObject(name).also {
        it.addComponent(Transform(Vector3f(x, 0f, 0f)))
        scene.addChild(it)
    }

    @Test
    fun MovedCopy_RepeatsItsStep() {
        val gate = obj("Gate", 0f)
        val copy = obj("Gate (Copy)", 1f)
        val repeat = DuplicateRepeat()
        repeat.record(listOf(gate), listOf(copy))

        copy.requireComponent<Transform>().translation.set(0f, 0f, 6f)
        copy.requireComponent<Transform>().rotation.y = 20f

        val step = repeat.stepsFor(listOf(copy)).orFail().single()
        assertEquals(Vector3f(0f, 0f, 6f), step.offset)
        assertEquals(Vector3f(0f, 20f, 0f), step.rotation)
    }

    @Test
    fun OtherTargets_GetAPlainDuplicate() {
        val gate = obj("Gate", 0f)
        val copy = obj("Gate (Copy)", 1f)
        val other = obj("Rock", 5f)
        val repeat = DuplicateRepeat()
        repeat.record(listOf(gate), listOf(copy))

        assertNull(repeat.stepsFor(listOf(gate)), "the original is not a copy")
        assertNull(repeat.stepsFor(listOf(copy, other)), "every target must be a copy")
        assertNull(repeat.stepsFor(emptyList()))

        scene.removeChild(copy)
        assertNull(repeat.stepsFor(listOf(copy)), "an undone copy is forgotten")
    }

    @Test
    fun ANewDuplicate_ForgetsTheEarlierOne() {
        val a = obj("A", 0f)
        val aCopy = obj("A (Copy)", 1f)
        val b = obj("B", 0f)
        val bCopy = obj("B (Copy)", 1f)
        val repeat = DuplicateRepeat()
        repeat.record(listOf(a), listOf(aCopy))
        repeat.record(listOf(b), listOf(bCopy))

        assertNull(repeat.stepsFor(listOf(aCopy)))
        assertEquals(Vector3f(1f, 0f, 0f), repeat.stepsFor(listOf(bCopy)).orFail().single().offset)

        repeat.record(listOf(a), listOf(a))
        assertNull(repeat.stepsFor(listOf(bCopy)), "a failed duplicate records nothing")
    }
}
