package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.components.StatsComponent
import imgui.ImGui
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class StatsInspectorRenderTest {
    private val stats = StatsComponent()
    private lateinit var engine: Engine

    @BeforeEach
    fun setup() {
        ImGuiTestHarness.open(theme = "dark")
        val strings = mockk<StringManager>(relaxed = true)
        every { strings.getString(any()) } answers { firstArg<String>().substringAfterLast('.') }
        every { strings.getString(any(), *anyVararg()) } answers { firstArg<String>().substringAfterLast('.') }
        engine = mockk(relaxed = true) { every { stringManager } returns strings }
        StringListEditor.lastRects.clear()
        frames(3)
    }

    @AfterEach
    fun teardown() {
        ImGuiTestHarness.close()
    }

    private fun frames(n: Int) = repeat(n) {
        ImGuiTestHarness.windowFrame("Inspector", 20f, 20f, width = 500f, height = 700f) { stats.imgui(engine) }
    }

    private fun click(key: String) {
        val r = requireNotNull(StringListEditor.lastRects[key]) { "$key not drawn" }
        val io = ImGui.getIO()
        io.addMousePosEvent((r[0] + r[2]) / 2f, (r[1] + r[3]) / 2f)
        frames(1)
        io.addMouseButtonEvent(0, true)
        frames(1)
        io.addMouseButtonEvent(0, false)
        frames(2)
    }

    @Test
    fun StatsInspector_AStatTypedOnANewComponentIsLive() {
        click("stats.header")
        click("stats.add")
        click("stats.0.value")
        "health=20:10:50".forEach {
            ImGui.getIO().addInputCharactersUTF8(it.toString())
            frames(2)
        }
        assertEquals(listOf("health=20:10:50"), stats.stats.toList())
        assertEquals(20f, stats.set.value("health"))
    }
}
