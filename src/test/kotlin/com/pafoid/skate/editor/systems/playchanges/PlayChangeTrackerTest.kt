package com.pafoid.skate.editor.systems.playchanges

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.CompositeCommand
import com.pafoid.skate.editor.commands.objects.ComponentValues
import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand
import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand.Change
import com.pafoid.skate.editor.commands.objects.EditScriptPropertiesCommand
import com.pafoid.skate.editor.commands.objects.KeepPlayChangesCommand
import com.pafoid.skate.editor.commands.objects.SetComponentFieldCommand
import com.pafoid.skate.editor.commands.objects.TransformCommand
import com.pafoid.skate.editor.imgui.components.TransformEditTracker
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.components.PointLightComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.requireComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.sqrt

class PlayChangeTrackerTest {
    private val serializer = Serializer()
    private val tracker = PlayChangeTracker()

    private fun scene() = Scene("Main").apply {
        addChild(GameObject("Lamp").addComponent(Transform()).addComponent(PointLightComponent(intensity = 1f)))
        val racer = ScriptComponent("racer.kts", mutableMapOf("drag" to "0.5", "turnRate" to "2"))
        addChild(GameObject("Racer").addComponent(racer))
    }

    private fun Scene.lamp() = children.single { it.name == "Lamp" }.requireComponent<PointLightComponent>()
    private fun Scene.racer() = children.single { it.name == "Racer" }.requireComponent<ScriptComponent>()
    private fun field(name: String) = ComponentValues.fields(PointLightComponent::class.java).single { it.name == name }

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

    private fun Scene.lampObject() = children.single { it.name == "Lamp" }
    private fun Scene.pose() = lampObject().requireComponent<Transform>()

    private fun move(scene: Scene, change: (Transform) -> Unit): TransformCommand {
        val next = TransformCommand.snapshot(scene.pose()).also(change)
        return TransformCommand(scene.lampObject(), scene.pose(), next).also(::run)
    }

    @Test
    fun PlayChangeTracker_AMovedTurnedAndScaledObjectIsOffered_AndTheKeptPoseIsExact() {
        val (restored, rows) = stop(scene()) { s ->
            move(s) { it.translation.set(4f, 5f, 6f) }
            move(s) { it.rotation.set(0f, 90f, 0f) }
            move(s) { it.scale.set(2f, 2f, 2f) }
            assertEquals(setOf("translation", "rotation", "scale"), tracker.markedNames(s.pose()))
        }

        assertEquals(setOf("translation", "rotation", "scale"), rows.map { it.label }.toSet())
        val keep = KeepPlayChangesCommand(rows.filter { it.label != "scale" })
        keep.execute()
        assertEquals(Transform(Vector3f(4f, 5f, 6f), Vector3f(1f), Vector3f(0f, 90f, 0f)), restored.pose())
        assertEquals(sqrt(0.5f), restored.pose().orientation.y(), 1e-5f)
        keep.undo()
        assertEquals(Transform(), restored.pose())
    }

    @Test
    fun PlayChangeTracker_WhatThePhysicsWroteIsNotOffered() {
        val (_, rows) = stop(scene()) { s ->
            s.pose().translation.set(0f, -3f, 0f)
            move(s) { it.translation.x = 4f }
            s.pose().translation.set(9f, -8f, 7f)
            s.pose().rotation.set(10f, 20f, 30f)
        }

        val row = rows.single()
        assertEquals("translation", row.label)
        assertEquals(Vector3f(4f, 0f, 0f), row.playValue, "only the edited axis, with the value the user gave it")
    }

    @Test
    fun PlayChangeTracker_ABodyFallingDuringADrag_OffersOnlyTheDraggedAxis() {
        val (_, rows) = stop(scene()) { s ->
            val drag = TransformEditTracker()
            repeat(3) { frame ->
                s.pose().translation.y -= 1f
                drag.beforeDraw(s.pose())
                s.pose().translation.x = 1f + frame
                assertTrue(drag.afterDraw(s.lampObject(), s.pose(), interacting = true).isEmpty())
            }
            drag.beforeDraw(s.pose())
            run(TransformCommand(drag.afterDraw(s.lampObject(), s.pose(), interacting = false)))
        }

        assertEquals(Vector3f(3f, 0f, 0f), rows.single().playValue)
    }

    @Test
    fun PlayChangeTracker_AnUndoneMoveIsForgotten_ARedoneOneIsOffered() {
        val undo = { command: TransformCommand ->
            command.undo()
            tracker.record(command)
        }
        val (_, kept) = stop(scene()) { s ->
            move(s) { it.translation.x = 1f }
            val second = move(s) { it.translation.x = 2f }
            undo(second)
        }
        assertEquals(Vector3f(1f, 0f, 0f), kept.single().playValue)

        val (_, none) = stop(scene()) { s ->
            val move = move(s) { it.translation.x = 1f }
            undo(move)
            assertTrue(tracker.markedNames(s.pose()).isEmpty())
            s.pose().translation.y = -4f
        }
        assertTrue(none.isEmpty(), none.toString())

        val (_, redone) = stop(scene()) { s ->
            val move = move(s) { it.translation.x = 1f }
            undo(move)
            run(move)
        }
        assertEquals(Vector3f(1f, 0f, 0f), redone.single().playValue)
    }

    @Test
    fun PlayChangeTracker_UndoingAMoveMadeBeforePlay_IsOffered() {
        val scene = scene()
        val before = TransformCommand.snapshot(scene.pose())
        val moved = TransformCommand.snapshot(before).apply { translation.x = 3f }
        val command = TransformCommand(scene.lampObject(), before, moved).also { it.execute() }

        val (_, rows) = stop(scene) {
            command.undo()
            tracker.record(command)
        }

        assertEquals(Vector3f(3f, 0f, 0f), rows.single().editValue)
        assertEquals(Vector3f(), rows.single().playValue)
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
