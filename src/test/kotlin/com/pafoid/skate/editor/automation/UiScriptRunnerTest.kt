package com.pafoid.skate.editor.automation

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW

class UiScriptRunnerTest {
    private class FakeInput : UiInput {
        val frames = mutableListOf(mutableListOf<String>())
        override fun mouseMove(x: Float, y: Float) { frames.last() += "move ${x.toInt()},${y.toInt()}" }
        override fun mouseButton(button: Int, down: Boolean) { frames.last() += "button $button ${upDown(down)}" }
        override fun key(key: Int, down: Boolean, mods: Int) { frames.last() += "key $key ${upDown(down)}" }
        private fun upDown(down: Boolean) = if (down) "down" else "up"
        override fun text(text: String) { frames.last() += "text $text" }
        var consumed = true
        override fun keysConsumed() = consumed
        var focusedText = true
        override fun textFocused() = focusedText
        var origin = UiStep.Point(0f, 0f)
        override fun appOrigin() = origin
        var capturing = true
        val shots = mutableListOf<String>()
        override fun shot(name: String) = capturing.also { if (it) shots += name }
        val focused = mutableListOf<String>()
        override fun focusWindow(key: String) { focused += key }
        fun all() = frames.flatten()
    }

    private val window = UiNode.of("window.project_settings", "Project Settings")
    private val okButton = UiItem(listOf(window), UiNode.of("btn.ok", "OK"), 100f, 200f, 140f, 220f)

    private var items: List<UiItem> = listOf(okButton)
    private val input = FakeInput()
    private val log = mutableListOf<String>()

    private fun runner(text: String) = UiScriptRunner(UiScript.parse(text), { items }, input) { log += it }

    private fun UiScriptRunner.frames(n: Int, dt: Float = 1f / 60f) = repeat(n) {
        frame(dt)
        input.frames += mutableListOf<String>()
    }

    private fun UiScriptRunner.runToEnd(max: Int = 1000) {
        var n = 0
        while (state == UiScriptRunner.State.RUNNING && n++ < max) frames(1)
    }

    @Test
    fun Click_MovesThenPressesThenReleases_OneFrameEach_ThenWaitsAFrame() {
        val r = runner("""{"op":"click","path":"window.project_settings/btn.ok"}""")
        r.frames(3)
        assertEquals(listOf("move 120,210"), input.frames[0])
        assertEquals(listOf("button 0 down"), input.frames[1])
        assertEquals(listOf("button 0 up"), input.frames[2])
        r.runToEnd()
        assertEquals(UiScriptRunner.State.DONE, r.state)
        assertEquals(
            listOf("start: 1 steps", "ok 1/1 click window.project_settings/btn.ok (4 frames)", "done 1/1"),
            log,
        )
    }

    @Test
    fun Step_WaitsForItsItemToShow() {
        items = emptyList()
        val r = runner("""{"op":"click","path":"window.project_settings/btn.ok"}""")
        r.frames(5)
        assertTrue(input.all().isEmpty())
        items = listOf(okButton)
        r.runToEnd()
        assertEquals(UiScriptRunner.State.DONE, r.state)
        assertEquals(listOf("move 120,210", "button 0 down", "button 0 up"), input.all())
    }

    @Test
    fun HiddenItem_IsNotClicked() {
        items = listOf(okButton.copy(visible = false))
        val r = runner("""{"op":"click","path":"window.project_settings/btn.ok","timeout":3}""")
        r.runToEnd()
        assertEquals(UiScriptRunner.State.FAILED, r.state)
        assertTrue(input.all().isEmpty())
    }

    @Test
    fun NotFound_FailsAfterTimeout_ListingWhatShows_AndStops() {
        val r = runner(
            """
            {"op":"click","path":"window.project_settings/btn.apply","timeout":4}
            {"op":"click","path":"window.project_settings/btn.ok"}
            """.trimIndent()
        )
        r.runToEnd()
        assertEquals(UiScriptRunner.State.FAILED, r.state)
        assertEquals(0, r.finished)
        val fail = log.single { it.startsWith("FAIL") }
        val expected = "FAIL 1/2 click window.project_settings/btn.apply (line 1): not found after 4 frames"
        assertTrue(fail.startsWith(expected), fail)
        assertTrue(fail.contains("seen under window.project_settings: window.project_settings/btn.ok"), fail)
        assertEquals("failed at 1/2", log.last())
        assertTrue(input.all().isEmpty(), "the second step never ran")
    }

    @Test
    fun Ambiguous_Fails_NamingTheMatches() {
        items = listOf(okButton, okButton.copy(minX = 300f, maxX = 340f))
        val r = runner("""{"op":"click","path":"window.project_settings/btn.ok"}""")
        r.runToEnd()
        assertEquals(UiScriptRunner.State.FAILED, r.state)
        assertTrue(log.any { it.contains("matches 2 items") })
    }

    @Test
    fun MenuPath_OpensTheMenusOnItsWay() {
        val button = UiItem(emptyList(), UiNode.of(UiPath.MENU, "Main menu"), 0f, 0f, 20f, 20f)
        val menu = UiNode.of(UiPath.MENU)
        val settings = UiItem(listOf(menu), UiNode.of("menu.settings", "Settings"), 0f, 100f, 80f, 120f)
        val entryNode = UiNode(listOf("project_settings"), "Project Settings")
        val entry = UiItem(listOf(menu, UiNode.of("menu.settings")), entryNode, 100f, 100f, 200f, 120f)
        items = listOf(button)
        val r = runner("""{"op":"click","path":"menu/menu.settings/project_settings"}""")
        r.frames(3)
        assertEquals(listOf("move 10,10", "button 0 down", "button 0 up"), input.all(), "the hamburger button first")
        items = listOf(button, settings)
        r.frames(8)
        assertTrue(input.all().contains("move 40,110"), "then the Settings menu: ${input.all()}")
        items = listOf(button, settings, entry)
        r.runToEnd()
        assertEquals(UiScriptRunner.State.DONE, r.state)
        assertEquals(listOf("move 150,110", "button 0 down", "button 0 up"), input.all().takeLast(3))
    }

    @Test
    fun Type_DoubleClicksSelectsAllTypesAndPressesEnter() {
        val r = runner("""{"op":"type","path":"window.project_settings/btn.ok","text":"75"}""")
        r.runToEnd()
        val ctrl = GLFW.GLFW_KEY_LEFT_CONTROL
        assertEquals(
            listOf(
                "move 120,210", "button 0 down", "button 0 up", "button 0 down", "button 0 up",
                "key $ctrl down", "key ${GLFW.GLFW_KEY_A} down", "key ${GLFW.GLFW_KEY_A} up", "key $ctrl up",
                "text 75", "key ${GLFW.GLFW_KEY_ENTER} down", "key ${GLFW.GLFW_KEY_ENTER} up",
            ),
            input.all(),
        )
        assertEquals(UiScriptRunner.State.DONE, r.state)
    }

    @Test
    fun Drag_MovesInStepsWhileHeld() {
        val r = runner("""{"op":"drag","path":"window.project_settings/btn.ok","dx":40,"frames":4}""")
        r.runToEnd()
        assertEquals(
            listOf(
                "move 120,210", "button 0 down",
                "move 130,210", "move 140,210", "move 150,210", "move 160,210", "button 0 up",
            ),
            input.all(),
        )
    }

    @Test
    fun WaitSeconds_CountsFrameTime() {
        val r = runner("""{"op":"wait","seconds":0.5}""")
        r.frames(4, dt = 0.1f)
        assertEquals(UiScriptRunner.State.RUNNING, r.state)
        r.frames(4, dt = 0.1f)
        assertEquals(UiScriptRunner.State.DONE, r.state)
    }

    @Test
    fun Expect_ChecksTheShownValue() {
        val node = UiNode.of("lbl.export.target_fps", "Target FPS")
        val fps = UiItem(listOf(window), node, 0f, 0f, 10f, 10f, value = "60 FPS")
        items = listOf(fps)
        val r = runner("""{"op":"expect","path":"window.project_settings/lbl.export.target_fps","text":"30 FPS"}""")
        r.runToEnd()
        assertEquals(UiScriptRunner.State.FAILED, r.state)
        assertTrue(log.any { it.endsWith("shows '60 FPS', not '30 FPS'") }, log.toString())

        items = listOf(fps.copy(value = "30 FPS"))
        val ok = runner("""{"op":"expect","path":"window.project_settings/lbl.export.target_fps","text":"30 FPS"}""")
        ok.runToEnd()
        assertEquals(UiScriptRunner.State.DONE, ok.state)
    }

    @Test
    fun Expect_WaitsForTheValue_AndFailsAfterItsTimeout() {
        val saved = okButton.copy(value = "saving")
        items = listOf(saved)
        val script = """{"op":"expect","path":"window.project_settings/btn.ok","text":"saved","timeout":10}"""
        val late = runner(script)
        late.frames(8)
        assertEquals(UiScriptRunner.State.RUNNING, late.state, log.toString())
        items = listOf(saved.copy(value = "saved"))
        late.runToEnd()
        assertEquals(UiScriptRunner.State.DONE, late.state, log.toString())

        items = listOf(saved)
        val never = runner(script)
        never.frames(10)
        assertEquals(UiScriptRunner.State.RUNNING, never.state)
        never.frames(1)
        assertEquals(UiScriptRunner.State.FAILED, never.state)
        assertTrue(log.any { it.endsWith("after 10 frames shows 'saving', not 'saved'") }, log.toString())
    }

    @Test
    fun FirstStep_WaitsUntilTheEditorIsReady() {
        var ready = false
        val r = UiScriptRunner(
            UiScript.parse("""{"op":"click","path":"window.project_settings/btn.ok"}"""), { items }, input,
            ready = { ready },
        ) { log += it }
        r.frames(200)
        assertTrue(input.all().isEmpty())
        ready = true
        r.frames(1)
        ready = false
        r.runToEnd()
        assertEquals(UiScriptRunner.State.DONE, r.state, "only the first step waits: $log")
    }

    @Test
    fun ExpectNotVisible_WaitsForTheItemToGo() {
        val r = runner("""{"op":"expect","path":"window.project_settings/btn.ok","visible":false,"timeout":10}""")
        r.frames(3)
        assertEquals(UiScriptRunner.State.RUNNING, r.state)
        items = emptyList()
        r.runToEnd()
        assertEquals(UiScriptRunner.State.DONE, r.state)
    }

    @Test
    fun EmptyScript_IsDoneAtOnce() {
        assertEquals(UiScriptRunner.State.DONE, runner("// nothing").state)
    }

    @Test
    fun Click_AtAPointWithModifiers_HoldsThemAroundThePress() {
        val r = runner("""{"op":"click","path":"window.project_settings/btn.ok","x":0.25,"y":0.5,"mods":"ctrl"}""")
        r.runToEnd()
        assertEquals(
            listOf(
                "move 110,210", "key ${GLFW.GLFW_KEY_LEFT_CONTROL} down", "button 0 down", "button 0 up",
                "key ${GLFW.GLFW_KEY_LEFT_CONTROL} up",
            ),
            input.all(),
        )
    }

    @Test
    fun Click_UnderAModal_Fails_AndAClickInsideItWorks() {
        val modal = UiNode.of("lbl.confirm")
        val marker = UiItem(listOf(modal), UiNode.of(UiNode.MODAL), 0f, 0f, 0f, 0f)
        items = listOf(okButton, marker)
        val covered = runner("""{"op":"click","path":"window.project_settings/btn.ok"}""")
        covered.runToEnd()
        assertEquals(UiScriptRunner.State.FAILED, covered.state)
        assertTrue(log.any { it.contains("covered by the open modal 'lbl.confirm'") }, log.toString())
        assertTrue(input.all().isEmpty())

        val inside = okButton.copy(scope = listOf(modal), node = UiNode.of("btn.yes"))
        items = listOf(inside, marker)
        runner("""{"op":"click","path":"lbl.confirm/btn.yes"}""").runToEnd()
        assertEquals(listOf("move 120,210", "button 0 down", "button 0 up"), input.all())
    }

    @Test
    fun ClippedItem_IsRevealedUntilItShows_ThenClicked() {
        items = listOf(okButton.copy(visible = false))
        val reveals = mutableListOf<UiPath?>()
        val r = UiScriptRunner(
            UiScript.parse("""{"op":"click","path":"window.project_settings/btn.ok"}"""), { items }, input,
            { reveals += it },
        ) { log += it }
        r.frames(3)
        assertTrue(reveals.any { it?.toString() == "window.project_settings/btn.ok" })
        items = listOf(okButton)
        r.runToEnd()
        assertEquals(UiScriptRunner.State.DONE, r.state)
        assertEquals(null, reveals.last())
    }

    @Test
    fun Tab_FocusesTheWindow() {
        val r = runner("""{"op":"tab","window":"window.console"}""")
        r.runToEnd()
        assertEquals(UiScriptRunner.State.DONE, r.state)
        assertEquals(listOf("window.console"), input.focused)
    }

    @Test
    fun Key_NothingConsumesIt_FailsTheStep() {
        input.consumed = false
        val r = runner("""{"op":"key","keys":"shift+f"}""")
        r.runToEnd()
        assertEquals(UiScriptRunner.State.FAILED, r.state)
        assertTrue(log.any { it.contains("FAIL 1/1") && it.contains("nothing handled key") }, log.toString())
    }

    @Test
    fun Key_ThatClosesTheFieldBeingTypedIn_PassesTheStep() {
        input.consumed = false
        val r = runner("""{"op":"key","keys":"escape"}""")
        r.frames(1)
        input.focusedText = false
        r.runToEnd()
        assertEquals(UiScriptRunner.State.DONE, r.state, log.toString())
    }

    @Test
    fun Key_AShortcutConsumesIt_PassesTheStep() {
        val r = runner("""{"op":"key","keys":"shift+f"}""")
        r.runToEnd()
        assertEquals(UiScriptRunner.State.DONE, r.state)
    }

    private fun windowAt(x: Float, y: Float, vararg keys: String) = UiItem(
        keys.map { UiNode.of(it) }, UiNode.of(UiNode.WINDOW), x, y, x + 200f, y + 100f, visible = false,
    )

    @Test
    fun ClickAt_CountsPixelsFromTheWindow_OrFromTheEditor() {
        items = listOf(windowAt(300f, 50f, "window.a"), windowAt(600f, 60f, "window.b"))
        input.origin = UiStep.Point(1000f, 0f)
        val r = runner(
            """
            {"op":"click","window":"window.b","x":20,"y":30}
            {"op":"click","x":5,"y":6,"button":"right"}
            """.trimIndent()
        )
        r.runToEnd()
        assertEquals(
            listOf("move 620,90", "button 0 down", "button 0 up", "move 1005,6", "button 1 down", "button 1 up"),
            input.all(),
        )
    }

    @Test
    fun ClickAt_OutsideTheWindow_OrUnderAModal_Fails() {
        items = listOf(windowAt(300f, 50f, "window.a"))
        assertEquals(UiScriptRunner.State.FAILED, ended("""{"op":"click","window":"window.a","x":201,"y":5}"""))
        assertTrue(log.any { it.contains("outside the window, at 300,50 (200x100)") }, log.toString())

        items += UiItem(listOf(UiNode.of("lbl.confirm")), UiNode.of(UiNode.MODAL), 0f, 0f, 0f, 0f)
        assertEquals(UiScriptRunner.State.FAILED, ended("""{"op":"click","window":"window.a","x":20,"y":5}"""))
        assertTrue(log.any { it.contains("covered by the open modal") }, log.toString())
        assertTrue(input.all().isEmpty())
    }

    @Test
    fun ModalDrawnByAWindow_IsReachedByEitherName() {
        val wizard = windowAt(100f, 100f, "window.wizard", "wizard.title")
        val create = okButton.copy(scope = wizard.scope, node = UiNode.of("btn.create"))
        items = listOf(
            UiItem(listOf(UiNode.of("wizard.title")), UiNode.of(UiNode.MODAL), 0f, 0f, 0f, 0f), wizard, create,
        )
        assertEquals(UiScriptRunner.State.DONE, ended("""{"op":"click","window":"window.wizard","x":20,"y":5}"""))
        assertEquals(UiScriptRunner.State.DONE, ended("""{"op":"click","window":"wizard.title","x":20,"y":5}"""))
        assertEquals(UiScriptRunner.State.DONE, ended("""{"op":"click","path":"window.wizard/btn.create"}"""))
    }

    @Test
    fun TypeWithoutAPath_WaitsForAFocusedField_ThenTypesWithoutClicking() {
        input.focusedText = false
        val r = runner("""{"op":"type","text":"Demo","enter":false}""")
        r.frames(3)
        assertTrue(input.all().isEmpty())
        input.focusedText = true
        r.runToEnd()
        assertEquals(UiScriptRunner.State.DONE, r.state)
        assertTrue(input.all().none { it.startsWith("button") }, input.all().toString())
        assertEquals("text Demo", input.all().last())

        input.focusedText = false
        assertEquals(UiScriptRunner.State.FAILED, ended("""{"op":"type","text":"x","timeout":3}"""))
        assertTrue(log.any { it.contains("no text field has the focus") }, log.toString())
    }

    @Test
    fun Shot_IsTakenByNameAndLogsWhereTheWindowsAre_OrFailsWithNothingToTakeIt() {
        items = listOf(windowAt(300f, 50f, "window.a"))
        assertEquals(UiScriptRunner.State.DONE, ended("""{"op":"shot","name":"form"}"""))
        assertEquals(listOf("form"), input.shots)
        assertTrue("shot form: window.a at 300,50 (200x100)" in log, log.toString())

        input.capturing = false
        assertEquals(UiScriptRunner.State.FAILED, ended("""{"op":"shot","name":"form"}"""))
    }

    private fun ended(text: String): UiScriptRunner.State = runner(text).also { it.runToEnd() }.state
}
