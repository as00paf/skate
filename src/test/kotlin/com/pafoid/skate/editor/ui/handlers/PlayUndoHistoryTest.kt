package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.commands.objects.ComponentValues
import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand
import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand.Change
import com.pafoid.skate.editor.commands.objects.RenameGameObjectCommand
import com.pafoid.skate.editor.commands.objects.TransformCommand
import com.pafoid.skate.editor.systems.SceneEdits
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.actions.PlayRequest
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.PointLightComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.EngineAction
import com.pafoid.skate.engine.getComponent
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The edit-mode undo history survives Play, Reset and Stop. */
class PlayUndoHistoryTest {
    private val events = EventSystem()
    private val serializer = Serializer()
    private val sceneManager =
        SceneManager(mockk(relaxed = true), events, serializer, mockk(relaxed = true), mockk(relaxed = true))
    private var playing = false
    private val engine = mockk<Engine>(relaxed = true).also {
        every { it.eventSystem } returns events
        every { it.sceneManager } returns sceneManager
        every { it.serializer } returns serializer
        every { it.runtimePlaying } answers { playing }
        every { it.paused } returns false
    }
    private val undo = UndoRedoManager(events, mockk(relaxed = true), SceneEdits(sceneManager, events))
    private val handler = PlayModeHandler(engine, undo).also { it.init() }
    private val intensity = ComponentValues.fields(PointLightComponent::class.java).single { it.name == "intensity" }

    init {
        events.subscribe<EngineAction.SetRuntimePlaying> { playing = it.playing }
        val lamp = GameObject("Lamp").addComponent(Transform()).addComponent(PointLightComponent(intensity = 1f))
        sceneManager.openScene(Scene("Main").apply { addChild(lamp) })
    }

    private fun lampObject() = sceneManager.currentScene!!.children.single()
    private fun lamp() = lampObject().getComponent<PointLightComponent>()!!
    private fun x() = lampObject().getComponent<Transform>()!!.translation.x

    private fun act(action: PlayRequest) {
        handler.request(action)
        handler.update()
    }

    private fun setIntensity(value: Float) =
        undo.executeCommand(EditComponentFieldsCommand(lamp(), mapOf(intensity to Change(lamp().intensity, value))))

    private fun moveTo(x: Float) {
        val transform = lampObject().getComponent<Transform>()!!
        val moved = TransformCommand.snapshot(transform).apply { translation.x = x }
        undo.executeCommand(TransformCommand(lampObject(), transform, moved))
    }

    @Test
    fun PlayUndoHistory_EditPlayStop_UndoesTheEditOnTheRestoredScene() {
        val before = lampObject()
        moveTo(3f)
        undo.executeCommand(RenameGameObjectCommand(lampObject(), "Lantern", "Lamp"))
        setIntensity(2f)

        act(PlayRequest.Play)
        act(PlayRequest.Stop)

        assertNotSame(before, lampObject(), "Stop puts a restored copy in place")
        assertEquals(3, undo.getUndoCount())
        undo.undo()
        assertEquals(1f, lamp().intensity)
        undo.undo()
        assertEquals("Lamp", lampObject().name)
        undo.undo()
        assertEquals(0f, x())
        undo.redo()
        assertEquals(3f, x(), "redo also reaches the restored copy")
    }

    @Test
    fun PlayUndoHistory_TheSavedPoint_SurvivesPlayAndReset() {
        val scene = { checkNotNull(sceneManager.currentScene) }
        moveTo(3f)
        scene().isDirty = false
        moveTo(4f)
        undo.undo()
        assertFalse(scene().isDirty)

        act(PlayRequest.Play)
        moveTo(5f)
        act(PlayRequest.Reset)
        moveTo(6f)
        act(PlayRequest.Stop)

        assertFalse(scene().isDirty)
        undo.undo()
        assertTrue(scene().isDirty)
        undo.redo()
        assertFalse(scene().isDirty)
    }

    @Test
    fun PlayUndoHistory_PlayStepsAndResets_LeaveTheEditHistory() {
        setIntensity(2f)
        act(PlayRequest.Play)
        moveTo(5f)
        act(PlayRequest.Reset)
        moveTo(6f)
        act(PlayRequest.Stop)

        assertEquals(1, undo.getUndoCount(), "Play's own steps are gone; the edit step is back")
        undo.undo()
        assertEquals(1f, lamp().intensity)
    }

    @Test
    fun PlayUndoHistory_KeepAfterStop_IsOneStepOnTopOfTheEditHistory() {
        moveTo(3f)
        act(PlayRequest.Play)
        setIntensity(4f)
        act(PlayRequest.Stop)

        val row = handler.playChangesReview.rows.single()
        handler.keepPlayChanges(listOfNotNull(handler.playChangesReview.take(row)))

        assertEquals(2, undo.getUndoCount())
        undo.undo()
        assertEquals(1f, lamp().intensity, "the first undo takes back Keep only")
        assertEquals(3f, x())
        undo.undo()
        assertEquals(0f, x())
    }

    @Test
    fun PlayUndoHistory_PlayAgainAfterPlayEndedWithoutStop_KeepsEveryStep() {
        moveTo(3f)
        act(PlayRequest.Play)
        playing = false // Play ended on its own (a script quit): nothing was restored
        moveTo(4f)
        act(PlayRequest.Play)
        act(PlayRequest.Stop)

        assertEquals(2, undo.getUndoCount())
        undo.undo()
        assertEquals(3f, x())
    }
}
