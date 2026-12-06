package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.DirectionalLightComponent
import com.pafoid.skate.engine.ecs.components.PointLightComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SpotLightComponent
import com.pafoid.skate.engine.ecs.components.SpriteRenderer
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WaterComponent
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

/** EDT-10: direct inspector writes become one undoable edit per gesture. */
class InspectorEditTrackerTest {
    private var clock = 0L
    private val tracker = InspectorEditTracker { clock }

    @Test
    fun Drag_OverSeveralFrames_IsOneEditFromFirstToLastValue() {
        val light = PointLightComponent(intensity = 1f)
        tracker.track(light) { light.intensity = 2f }
        assertTrue(tracker.settle(anyItemActive = true).isEmpty(), "still dragging")
        tracker.track(light) { light.intensity = 3f }
        val edits = tracker.settle(anyItemActive = false)

        assertEquals(1, edits.size)
        val change = edits.single().changes.entries.single()
        assertEquals("intensity", change.key.name)
        assertEquals(1f, change.value.before)
        assertEquals(3f, change.value.after)
    }

    @Test
    fun Edit_UndoAndRedo_RestoreValues() {
        val light = PointLightComponent()
        tracker.track(light) { light.color.set(0.5f, 0.25f, 0f); light.intensity = 4f }
        val command = EditComponentFieldsCommand(light, tracker.settle(false).single().changes)

        command.undo()
        assertEquals(Vector3f(1f), light.color)
        assertEquals(1f, light.intensity)
        command.execute()
        assertEquals(Vector3f(0.5f, 0.25f, 0f), light.color)
        assertEquals(4f, light.intensity)
    }

    @Test
    fun VectorEditedInPlace_KeepsItsInstanceOnUndo() {
        val light = PointLightComponent()
        val color = light.color
        tracker.track(light) { color.x = 0f }
        EditComponentFieldsCommand(light, tracker.settle(false).single().changes).undo()
        assertTrue(light.color === color, "code holding the vector still sees it")
        assertEquals(1f, color.x)
    }

    @Test
    fun ValueChangedByACommandDuringTheCall_IsNotRecordedTwice() {
        val light = PointLightComponent()
        tracker.track(light) { light.intensity = 5f; clock++ }
        assertTrue(tracker.settle(false).isEmpty())
    }

    @Test
    fun ChangedBackToTheStartValue_IsNoEdit() {
        val light = PointLightComponent()
        tracker.track(light) { light.intensity = 9f }
        tracker.track(light) { light.intensity = 1f }
        assertTrue(tracker.settle(false).isEmpty())
    }

    @Test
    fun TransformAndAnimatorPlayback_AreNotTracked() {
        val transform = Transform()
        tracker.track(transform) { transform.translation.x = 4f }
        val animator = Animator()
        tracker.track(animator) { animator.currentTime = 1.5f; animator.isPlaying = true }
        assertTrue(tracker.settle(false).isEmpty())
    }

    @Test
    fun DragFromNull_UndoRestoresNull() {
        // EDT-122: REN-52's nullable water audio fields; a two-frame gesture must keep the recorded null.
        val water = WaterComponent()
        assertEquals(null, water.ambienceVolume)
        tracker.track(water) { water.ambienceVolume = 0.5f }
        tracker.track(water) { water.ambienceVolume = 0.8f }
        val change = tracker.settle(false).single().changes.entries.single()
        assertEquals("ambienceVolume", change.key.name)
        assertEquals(null, change.value.before)
        assertEquals(0.8f, change.value.after)

        val command = EditComponentFieldsCommand(water, mapOf(change.key to change.value))
        command.undo()
        assertEquals(null, water.ambienceVolume)
        command.execute()
        assertEquals(0.8f, water.ambienceVolume)
    }

    @ParameterizedTest
    @MethodSource("colourInspectors")
    fun ColourPickerGesture_UndoAndRedo_RestoreTheColour(name: String, component: Component, colour: Any, edit: () -> Unit, original: Any, edited: Any) {
        tracker.track(component, edit)
        val command = EditComponentFieldsCommand(component, tracker.settle(false).single().changes)

        command.undo()
        assertEquals(original, colour, name)
        command.execute()
        assertEquals(edited, colour, name)
    }

    @Test
    fun RenderComponentToggles_UndoRestoresThem() {
        val render = RenderComponent()
        tracker.track(render) { render.castShadow = false; render.receiveShadow = false; render.textureScale = 2f }
        val command = EditComponentFieldsCommand(render, tracker.settle(false).single().changes)

        command.undo()
        assertEquals(listOf(true, true, 1f), listOf(render.castShadow, render.receiveShadow, render.textureScale))
        command.execute()
        assertEquals(listOf(false, false, 2f), listOf(render.castShadow, render.receiveShadow, render.textureScale))
    }

    companion object {
        @JvmStatic
        fun colourInspectors(): List<Array<Any>> {
            val directional = DirectionalLightComponent()
            val point = PointLightComponent()
            val spot = SpotLightComponent()
            val sprite = SpriteRenderer()
            val red = Vector3f(1f, 0f, 0f)
            return listOf(
                arrayOf("directional", directional, directional.color, { directional.color.set(red) }, Vector3f(directional.color), red),
                arrayOf("point", point, point.color, { point.color.set(red) }, Vector3f(point.color), red),
                arrayOf("spot", spot, spot.color, { spot.color.set(red) }, Vector3f(spot.color), red),
                arrayOf("sprite", sprite, sprite.color, { sprite.color.set(1f, 0f, 0f, 0.5f) }, Vector4f(sprite.color), Vector4f(1f, 0f, 0f, 0.5f)),
            )
        }
    }
}
