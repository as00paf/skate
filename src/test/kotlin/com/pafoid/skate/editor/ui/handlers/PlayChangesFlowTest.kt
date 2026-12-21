package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.commands.objects.ComponentValues
import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand
import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand.Change
import com.pafoid.skate.editor.events.PlayChangesAction
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.actions.PlayRequest
import com.pafoid.skate.editor.ui.actions.WindowControls
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.PointLightComponent
import com.pafoid.skate.engine.events.EngineAction
import com.pafoid.skate.engine.getComponent
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PlayChangesFlowTest {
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
    private val undo = UndoRedoManager(events, mockk(relaxed = true))
    private val handler = PlayModeHandler(engine, undo).also { it.init() }
    private val shown = mutableListOf<String>()
    private val intensity = ComponentValues.fields(PointLightComponent::class.java).single { it.name == "intensity" }

    init {
        PlayChangesActionHandler(events, undo)
        events.subscribe<EngineAction.SetRuntimePlaying> { playing = it.playing }
        EditorViews.windows = object : WindowControls by WindowControls.None {
            override fun show(name: String) {
                shown += name
            }
        }
        val lamp = GameObject("Lamp").addComponent(PointLightComponent(intensity = 1f))
        sceneManager.openScene(Scene("Main").apply { addChild(lamp) })
    }

    private fun lamp() = sceneManager.currentScene!!.children.single().getComponent<PointLightComponent>()!!

    private fun act(action: PlayRequest) {
        handler.request(action)
        handler.update()
    }

    private fun setIntensity(value: Float) =
        undo.executeCommand(EditComponentFieldsCommand(lamp(), mapOf(intensity to Change(lamp().intensity, value))))

    @AfterEach
    fun resetViews() = EditorViews.reset()

    @Test
    fun PlayChanges_StopListsThePlayEdit_KeepWritesItAsOneUndoStep() {
        act(PlayRequest.Play)
        setIntensity(4f)
        assertTrue(handler.playChanges.isMarked(lamp(), "intensity"), "the inspector marks the field during Play")

        act(PlayRequest.Stop)

        assertEquals(1f, lamp().intensity, "Stop restores the edit scene first")
        assertEquals(listOf(PlayModeHandler.PLAY_CHANGES_WINDOW), shown)
        val row = handler.playChangesReview.rows.single()
        assertEquals(4f, row.playValue)

        events.publish(PlayChangesAction.Keep(listOfNotNull(handler.playChangesReview.take(row))))

        assertEquals(4f, lamp().intensity)
        assertTrue(sceneManager.currentScene!!.isDirty)
        assertTrue(handler.playChangesReview.isEmpty)
        assertEquals(1, undo.getUndoCount())
        undo.undo()
        assertEquals(1f, lamp().intensity)
    }

    @Test
    fun PlayChanges_DiscardLeavesTheEditScene() {
        act(PlayRequest.Play)
        setIntensity(4f)
        act(PlayRequest.TogglePlay)

        handler.playChangesReview.take(handler.playChangesReview.rows.single())

        assertEquals(1f, lamp().intensity)
        assertEquals(0, undo.getUndoCount())
    }

    @Test
    fun PlayChanges_EditModeEdits_EditsBeforeAReset_AndUnchangedValues_AreNotListed() {
        setIntensity(2f)
        act(PlayRequest.Play)
        setIntensity(5f)
        act(PlayRequest.Reset)
        assertFalse(handler.playChanges.isMarked(lamp(), "intensity"), "Reset drops the edits made before it")
        setIntensity(7f)
        setIntensity(2f)

        act(PlayRequest.Stop)

        assertTrue(handler.playChangesReview.isEmpty)
        assertTrue(shown.isEmpty())
        assertEquals(2f, lamp().intensity)
    }

    @Test
    fun PlayChanges_ANewPlayDropsTheRowsLeftFromTheLastStop() {
        act(PlayRequest.Play)
        setIntensity(4f)
        act(PlayRequest.Stop)
        assertFalse(handler.playChangesReview.isEmpty)

        act(PlayRequest.Play)

        assertTrue(handler.playChangesReview.isEmpty)
    }
}
