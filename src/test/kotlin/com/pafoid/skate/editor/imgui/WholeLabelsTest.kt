package com.pafoid.skate.editor.imgui

import imgui.ImGui
import imgui.flag.ImGuiWindowFlags
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

class WholeLabelsTest {
    private val fields = LinkedHashMap<String, InspectorLayout.Field>()

    @JvmField
    @RegisterExtension
    val imGuiContext = ImGuiTestHarness.PerTest(1200f, 800f)

    @BeforeEach
    fun setup() {
        InspectorLayout.probe = { fields[it.id] = it }
    }

    @AfterEach
    fun teardown() {
        InspectorLayout.probe = null
    }

    private fun draw(width: Float, vararg labels: String): Float {
        var widest = 0f
        repeat(3) {
            ImGuiTestHarness.frame {
                ImGui.setNextWindowPos(0f, 0f)
                ImGui.setNextWindowSize(width, 700f)
                ImGui.begin("whole_labels", ImGuiWindowFlags.NoSavedSettings)
                widest = labels.maxOf { ImGui.calcTextSize(it).x }
                val value = floatArrayOf(0f)
                MImGui.wholeLabels("test") {
                    labels.forEach { MImGui.row(it) { ImGui.dragFloat("##value", value) } }
                }
                ImGui.end()
            }
        }
        return widest
    }

    @Test
    fun WholeLabels_ALongLabelWidensTheColumnOfEveryRow() {
        val widest = draw(520f, "Langue", LONG)

        val short = fields.getValue("Langue")
        val long = fields.getValue(LONG)
        assertEquals(long.minX, short.minX)
        assertTrue(long.minX >= short.areaMinX + widest) { "the field starts at ${long.minX}, over the label" }
    }

    @Test
    fun WholeLabels_ALabelWithoutRoomBesideItsFieldGoesAboveIt() {
        draw(320f, "Langue", LONG)

        val short = fields.getValue("Langue")
        val long = fields.getValue(LONG)
        assertTrue(long.minX < short.minX)
    }

    private companion object {
        const val LONG = "Afficher la superposition de la manette"
    }
}
