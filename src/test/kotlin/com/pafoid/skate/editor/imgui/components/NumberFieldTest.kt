package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.InspectorLayout
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.NumberFieldFeedback
import com.pafoid.skate.editor.imgui.NumberProblem
import com.pafoid.skate.editor.imgui.linkedScale
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.components.Transform
import imgui.ImGui
import imgui.flag.ImGuiKey
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NumberFieldTest {
    private val transform = Transform()
    private val axisX = ArrayList<InspectorLayout.Field>()
    private var value = 0.5f
    private var id = 0
    private var at = 0f to 0f

    @AfterEach
    fun teardown() {
        InspectorLayout.probe = null
    }

    private fun transformRig(): FieldRig {
        InspectorLayout.probe = { if (it.id == "axis_X") axisX += it }
        return FieldRig(transform) {
            axisX.clear()
            transform.imgui()
        }
    }

    private fun FieldRig.enter(row: Int, text: String) {
        val field = axisX[row]
        openNumber((field.minX + field.maxX) / 2f, field.minY + 5f)
        type(text)
        key(ImGuiKey.Enter)
    }

    private fun rangedRig(range: FieldRange) = FieldRig(Transform()) {
        val shown = floatArrayOf(value)
        if (MImGui.dragFloatRanged("##ranged", shown, 0.1f, range)) value = shown[0]
        id = ImGui.getItemID()
        at = ImGui.getItemRectMinX() + 10f to ImGui.getItemRectMinY() + 5f
    }

    private fun FieldRig.enterRanged(text: String) {
        openNumber(at.first, at.second)
        type(text)
        key(ImGuiKey.Enter)
    }

    @Test
    fun NumberField_RefusesInfinity_AndTheSceneStillSaves() {
        transform.translation.set(3f, 0f, 0f)
        transformRig().use { rig ->
            rig.enter(TRANSLATION, "1e39")
            assertEquals(Vector3f(3f, 0f, 0f), transform.translation)
            assertTrue(Serializer().encodeFile(FileKind.SCENE, rig.scene).isNotEmpty())

            rig.enter(TRANSLATION, "7")
            assertEquals(Vector3f(7f, 0f, 0f), transform.translation, "the field still takes a value")
        }
    }

    @Test
    fun LinkedScale_MultipliesTheOtherAxes_AlsoWhenTheTextPassesThroughZero() {
        transform.scale.set(8f, 0.05f, 8f)
        transformRig().use { rig ->
            rig.enter(SCALE, "2")
            assertScale(2f, 0.0125f, 2f, transform.scale)
            rig.enter(SCALE, "0.5")
            assertScale(0.5f, 0.003125f, 0.5f, transform.scale)
            rig.enter(SCALE, "1e39")
            assertScale(0.5f, 0.003125f, 0.5f, transform.scale)
        }
    }

    @Test
    fun LinkedScale_AnAxisAtZero_HasNoRatioToKeep() {
        assertScale(2f, 0.05f, 8f, linkedScale(Vector3f(0f, 0.05f, 8f), 0, 2f))
        assertScale(2f, 0f, 4f, linkedScale(Vector3f(1f, 0f, 2f), 0, 2f))
        assertScale(2f, 2f, 2f, linkedScale(Vector3f(), 0, 2f))
    }

    @Test
    fun RangedField_RefusesAValueOutside_AndShowsTheRange() {
        rangedRig(FieldRange(0.0, 1.0, 0.0)).use { rig ->
            rig.enterRanged("5")
            assertEquals(0.5f, value)
            val problem = NumberFieldFeedback.shown(id)
            assertEquals(NumberProblem.OutOfRange(0.0, 1.0), problem)
            val message = problem?.message(rig.engine.stringManager)
            assertEquals("Enter 0 to 1: the value was not changed", message)
        }
    }

    @Test
    fun RangedField_TakesAValueWhoseFirstDigitsAreOutside() {
        value = 12f
        rangedRig(FieldRange(10.0, 20.0, 0.0)).use { rig ->
            rig.enterRanged("15")
            assertEquals(15f, value)
            assertNull(NumberFieldFeedback.shown(id))
        }
    }

    private fun assertScale(x: Float, y: Float, z: Float, actual: Vector3f) =
        assertTrue(Vector3f(x, y, z).equals(actual, 1e-6f), "expected $x, $y, $z but was $actual")

    private companion object {
        const val TRANSLATION = 0
        const val SCALE = 2
    }
}
