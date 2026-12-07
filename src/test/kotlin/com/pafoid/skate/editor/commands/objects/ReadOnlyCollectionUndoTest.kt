package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand.Change
import com.pafoid.skate.engine.ecs.components.Component
import kotlinx.serialization.Serializable
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import java.util.Collections

/**
 * EDT-144 (from PHY-33): a list or map field holding a read-only collection (`listOf`, `emptyList`, `Arrays.asList`,
 * `mapOf`) made undo throw, because the value was refilled in place with clear()/addAll(). It is now replaced by a
 * mutable copy; a mutable collection is still refilled in place.
 */
class ReadOnlyCollectionUndoTest {
    @Serializable
    data class Entry(val name: String, val weight: Float)

    private class Shape : Component() {
        val points: List<Float> = listOf(1f, 2f)
        val fixed: List<Float> = listOf(3f).let { java.util.Arrays.asList(*it.toTypedArray()) }
        val unmodifiable: List<Float> = Collections.unmodifiableList(arrayListOf(4f))
        val none: List<Float> = emptyList()
        val entries: List<Entry> = listOf(Entry("a", 1f))
        val weights: Map<String, Float> = mapOf("a" to 1f)
        val owned: MutableList<Float> = arrayListOf(5f)
    }

    private fun field(name: String) = ComponentValues.fields(Shape::class.java).single { it.name == name }

    /** The edit as the inspector records it: [after] written by the command, then undone. */
    private fun editAndUndo(shape: Shape, name: String, after: Any?): EditComponentFieldsCommand {
        val f = field(name)
        val before = ComponentValues.capture(shape, f)
        return EditComponentFieldsCommand(shape, mapOf(f to Change(before, after))).also { it.execute() }
    }

    @Test
    fun undo_OnAListOfValuesHeldByListOf_RestoresIt() {
        val shape = Shape()
        val command = editAndUndo(shape, "points", listOf(1f, 2f, 9f))
        assertEquals(listOf(1f, 2f, 9f), shape.points)

        command.undo()
        assertEquals(listOf(1f, 2f), shape.points)
        command.execute()
        assertEquals(listOf(1f, 2f, 9f), shape.points, "redo")
    }

    @Test
    fun undo_OnOtherReadOnlyLists_RestoresThem() {
        val shape = Shape()
        for ((name, after) in listOf("fixed" to listOf(3f, 4f), "unmodifiable" to emptyList(), "none" to listOf(7f))) {
            val before = field(name).get(shape)
            val command = editAndUndo(shape, name, after)
            assertEquals(after, field(name).get(shape), name)
            command.undo()
            assertEquals(before, field(name).get(shape), name)
        }
    }

    @Test
    fun undo_OnStructuredReadOnlyListsAndMaps_RestoresThem() {
        val shape = Shape()
        val entries = field("entries")
        val weights = field("weights")
        val beforeEntries = ComponentValues.capture(shape, entries)
        val beforeWeights = ComponentValues.capture(shape, weights)
        entries.set(shape, listOf(Entry("b", 2f)))
        weights.set(shape, mapOf("b" to 2f, "c" to 3f))
        val command = EditComponentFieldsCommand(
            shape,
            mapOf(
                entries to Change(beforeEntries, ComponentValues.capture(shape, entries)),
                weights to Change(beforeWeights, ComponentValues.capture(shape, weights)),
            ),
        )

        command.undo()
        assertEquals(listOf(Entry("a", 1f)), shape.entries)
        assertEquals(mapOf("a" to 1f), shape.weights)
        command.execute()
        assertEquals(listOf(Entry("b", 2f)), shape.entries)
        assertEquals(mapOf("b" to 2f, "c" to 3f), shape.weights)
    }

    @Test
    fun aMutableList_IsStillRefilledInPlace() {
        val shape = Shape()
        val held = shape.owned
        editAndUndo(shape, "owned", listOf(6f, 7f)).undo()
        assertSame(held, shape.owned, "code holding the list sees the change")
        assertEquals(listOf(5f), held)
    }
}
