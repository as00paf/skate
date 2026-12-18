package com.pafoid.skate.editor.systems.playchanges

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.CompositeCommand
import com.pafoid.skate.editor.commands.objects.ComponentValues
import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand
import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand.Change
import com.pafoid.skate.editor.commands.objects.EditScriptPropertiesCommand
import com.pafoid.skate.editor.commands.objects.SetComponentFieldCommand
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.components.PointLightComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PlayChangeTrackerTest {
    private val serializer = Serializer()
    private val tracker = PlayChangeTracker()

    private fun scene() = Scene("Main").apply {
        addChild(GameObject("Lamp").addComponent(Transform()).addComponent(PointLightComponent(intensity = 1f)))
        val racer = ScriptComponent("racer.kts", mutableMapOf("drag" to "0.5", "turnRate" to "2"))
        addChild(GameObject("Racer").addComponent(racer))
    }

    private fun Scene.lamp() = children.single { it.name == "Lamp" }.getComponent<PointLightComponent>()!!
    private fun Scene.racer() = children.single { it.name == "Racer" }.getComponent<ScriptComponent>()!!
    private fun field(name: String) = ComponentValues.fields(PointLightComponent::class.java).single { it.name == name }

    /** Plays [play] on the scene, then restores the edit scene as Stop does; returns the rows Stop would list. */
    private fun stop(edit: Scene, play: (Scene) -> Unit): Pair<Scene, List<PlayChange>> {
        val snapshot = ScenePlaySnapshot.capture(edit, serializer)
        tracker.begin()
        play(edit)
        val captured = tracker.capture()
        val restored = snapshot.decode(serializer)
        return restored to tracker.resolve(captured, listOf(restored))
    }

    private fun run(command: Command) {
        command.execute()
        tracker.record(command)
    }

    @Test
    fun PlayChangeTracker_ListsAnInspectorEditWithItsEditAndPlayValues() {
        val (restored, rows) = stop(scene()) { s ->
            run(EditComponentFieldsCommand(s.lamp(), mapOf(field("intensity") to Change(1f, 4f))))
        }

        val row = rows.single()
        assertEquals("Lamp", row.entity)
        assertEquals("PointLightComponent", row.componentType)
        assertEquals("intensity", row.label)
        assertEquals(1f, row.editValue)
        assertEquals(4f, row.playValue)
        assertTrue(row.component.get() === restored.lamp(), "the row points at the restored edit scene's component")
    }

    @Test
    fun PlayChangeTracker_RecordsSetFieldAndCompositeEdits_KeepsTheLastValue() {
        val (_, rows) = stop(scene()) { s ->
            tracker.record(SetComponentFieldCommand(s.lamp(), field("linear"), 0.3f).also { it.execute() })
            val red = mapOf(field("color") to Change(Vector3f(1f), Vector3f(1f, 0f, 0f)))
            val step = { EditComponentFieldsCommand(s.lamp(), red) }
            val composite = CompositeCommand("command.CompositeCommand.edit", "Edit", listOf(step))
            composite.execute()
            tracker.record(composite)
            s.lamp().linear = 0.4f
        }

        assertEquals(listOf("linear", "color"), rows.map { it.label })
        assertEquals(0.4f, rows[0].playValue, "the value at Stop, not the one of the first edit")
        assertEquals(Vector3f(1f, 0f, 0f), rows[1].playValue)
    }

    @Test
    fun PlayChangeTracker_ScriptParametersAreListedOneByOne() {
        val (_, rows) = stop(scene()) { s ->
            val edit = EditScriptPropertiesCommand(s.racer(), mapOf("drag" to "0.8", "turnRate" to "2"))
            edit.execute()
            tracker.record(edit)
        }

        val row = rows.single()
        assertEquals("drag", row.label)
        assertEquals("0.5", row.editValue)
        assertEquals("0.8", row.playValue)
    }

    @Test
    fun PlayChangeTracker_EditsBackToTheEditValue_AndGameChanges_AreNotListed() {
        val (_, rows) = stop(scene()) { s ->
            val command = EditComponentFieldsCommand(s.lamp(), mapOf(field("intensity") to Change(1f, 4f)))
            command.execute()
            tracker.record(command)
            command.undo()
            tracker.record(command)
            s.lamp().quadratic = 9f
            s.racer().properties["turnRate"] = "7"
        }

        assertTrue(rows.isEmpty(), rows.toString())
    }

    @Test
    fun PlayChangeTracker_ObjectsMadeInPlayHaveNoRow() {
        val (_, rows) = stop(scene()) { s ->
            val spawned = PointLightComponent()
            s.addChild(GameObject("Spawned").addComponent(spawned))
            run(EditComponentFieldsCommand(spawned, mapOf(field("intensity") to Change(1f, 3f))))
        }

        assertTrue(rows.isEmpty())
    }

    @Test
    fun PlayChangeTracker_RecordsOnlyBetweenBeginAndCapture_MarksEditedFields() {
        val s = scene()
        val edit = EditComponentFieldsCommand(s.lamp(), mapOf(field("intensity") to Change(1f, 4f)))
        tracker.record(edit)
        assertFalse(tracker.isMarked(s.lamp(), "intensity"), "not recording before Play")

        tracker.begin()
        tracker.record(edit)
        tracker.record(EditScriptPropertiesCommand(s.racer(), mapOf("drag" to "0.9", "turnRate" to "2")))
        assertTrue(tracker.isMarked(s.lamp(), "intensity"))
        assertFalse(tracker.isMarked(s.lamp(), "linear"))
        assertTrue(tracker.isMarked(s.racer(), "drag"))
        assertFalse(tracker.isMarked(s.racer(), "turnRate"))
        assertEquals(setOf("properties", "drag"), tracker.markedNames(s.racer()))

        tracker.capture()
        assertFalse(tracker.isRecording)
        assertFalse(tracker.isMarked(s.lamp(), "intensity"), "Stop ends the markers")
    }
}
