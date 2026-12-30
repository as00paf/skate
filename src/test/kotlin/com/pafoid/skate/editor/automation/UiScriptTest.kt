package com.pafoid.skate.editor.automation

import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.lwjgl.glfw.GLFW

class UiScriptTest {
    private fun error(text: String): String = assertThrows<UiScriptException> { UiScript.parse(text) }.message.orFail()

    @Test
    fun UiScript_LogStepParsesTextAndErrorFlag() {
        val s = UiScript.parse(
            "{\"op\":\"log\",\"text\":\"boom\",\"error\":true}\n{\"op\":\"log\",\"text\":\"hi\"}",
        ).steps
        assertEquals(UiStep.Log("boom", true, 1), s[0])
        assertEquals(false, (s[1] as UiStep.Log).error)
    }

    @Test
    fun Parse_EveryOp_WithDefaults() {
        val script = UiScript.parse(
            """
            // Opens Project Settings
            {"op":"click","path":"menu/menu.settings/project_settings"}

            {"op":"click","path":"a/b","button":"right","double":true,"timeout":5}
            {"op":"hover","path":"a/b"}
            {"op":"type","path":"a/name","text":"Demo","enter":false}
            {"op":"drag","path":"a/x","dx":20}
            {"op":"key","keys":"ctrl+s"}
            {"op":"wait","seconds":1.5}
            {"op":"wait","path":"popup/30 FPS"}
            {"op":"expect","path":"a/fps","text":"30 FPS"}
            {"op":"expect","path":"a/fps","visible":false}
            """.trimIndent()
        )
        val s = script.steps
        assertEquals(10, s.size)
        val menu = UiPath.parse("menu/menu.settings/project_settings")
        assertEquals(UiStep.Click(menu, UiStep.Button.LEFT, false, UiScript.DEFAULT_TIMEOUT, 2), s[0])
        assertEquals(UiStep.Click(UiPath.parse("a/b"), UiStep.Button.RIGHT, true, 5, 4), s[1])
        assertEquals(UiStep.Type(UiPath.parse("a/name"), "Demo", false, UiScript.DEFAULT_TIMEOUT, 6), s[3])
        val drag = UiStep.Drag(UiPath.parse("a/x"), 20f, 0f, UiScript.DEFAULT_DRAG_FRAMES, UiScript.DEFAULT_TIMEOUT, 7)
        assertEquals(drag, s[4])
        assertEquals(GLFW.GLFW_KEY_S, (s[5] as UiStep.Key).chord.key)
        assertEquals(1.5f, (s[6] as UiStep.Wait).seconds)
        assertEquals("popup/30 FPS", (s[7] as UiStep.Wait).path.toString())
        assertEquals("30 FPS", (s[8] as UiStep.Expect).text)
        assertEquals(false, (s[9] as UiStep.Expect).visible)
    }

    @Test
    fun Parse_Errors_NameTheLine() {
        assertTrue(error("\n{\"op\":\"jump\"}").startsWith("line 2: unknown op 'jump'"))
        assertTrue(error("{\"op\":\"click\",\"path\":\"a\",\"text\":\"x\"}").contains("unknown key 'text' for 'click'"))
        assertTrue(error("{\"op\":\"click\"}").contains("missing 'path'"))
        assertTrue(error("{\"op\":\"hover\",\"x\":0.5,\"y\":0.5}").contains("missing 'path' for 'hover'"))
        assertTrue(error("not json").startsWith("line 1: not valid JSON"))
        assertTrue(error("[1]").contains("must be a JSON object"))
        assertTrue(error("{\"op\":\"click\",\"path\":\"a//b\"}").contains("empty segment"))
        assertTrue(error("{\"op\":\"click\",\"path\":\"a\",\"button\":\"middle\"}").contains("'button'"))
        assertTrue(error("{\"op\":\"wait\",\"frames\":2,\"seconds\":1}").contains("exactly one of"))
        assertTrue(error("{\"op\":\"wait\",\"frames\":-1}").contains("'frames' must be an integer >= 0"))
        assertTrue(error("{\"op\":\"drag\",\"path\":\"a\"}").contains("'dx' or 'dy'"))
        assertTrue(error("{\"op\":\"key\",\"keys\":\"hyper+x\"}").contains("unknown modifier 'hyper'"))
        val timeout = error("{\"op\":\"click\",\"path\":\"a\",\"timeout\":0}")
        assertTrue(timeout.contains("'timeout' must be an integer >= 1"))
    }

    @Test
    fun Keys_ParseModifiersAndNamedKeys() {
        val chord = UiKeys.parse("Ctrl+Shift+Z")
        assertEquals(GLFW.GLFW_KEY_Z, chord.key)
        assertEquals(listOf(GLFW.GLFW_KEY_LEFT_CONTROL, GLFW.GLFW_KEY_LEFT_SHIFT), chord.modifiers)
        assertEquals(GLFW.GLFW_MOD_CONTROL or GLFW.GLFW_MOD_SHIFT, chord.mods)
        assertEquals(GLFW.GLFW_KEY_F5, UiKeys.parse("f5").key)
        assertEquals(GLFW.GLFW_KEY_7, UiKeys.parse("7").key)
        assertEquals(GLFW.GLFW_KEY_ESCAPE, UiKeys.parse("escape").key)
        assertThrows<IllegalArgumentException> { UiKeys.parse("f13") }
        assertThrows<IllegalArgumentException> { UiKeys.parse("ctrl+") }
    }

    @Test
    fun Parse_ClickPointModsAndTab() {
        val steps = UiScript.parse(
            """
            {"op":"click","path":"window.a/viewport.image","x":0.25,"y":0.75,"mods":"ctrl+shift"}
            {"op":"tab","window":"window.console"}
            """.trimIndent(),
        ).steps
        val click = steps[0] as UiStep.Click
        assertEquals(UiStep.Point(0.25f, 0.75f), click.at)
        assertEquals(listOf(GLFW.GLFW_KEY_LEFT_CONTROL, GLFW.GLFW_KEY_LEFT_SHIFT), click.mods.keys)
        assertEquals("window.console", (steps[1] as UiStep.Tab).window)
        assertTrue(error("{\"op\":\"click\",\"path\":\"a\",\"x\":2}").contains("fraction"))
    }

    @Test
    fun Click_WithoutAPath_IsAPixelPoint_AndTypeWithoutAPathGoesToTheFocus() {
        val s = UiScript.parse(
            """
            {"op":"click","window":"window.a","x":120,"y":80.5,"double":true}
            {"op":"click","x":10,"y":20}
            {"op":"type","text":"Demo"}
            {"op":"shot","name":"after-typing"}
            """.trimIndent()
        ).steps
        val left = UiStep.Button.LEFT
        assertEquals(UiRawStep.ClickAt("window.a", 120f, 80.5f, left, true, UiScript.DEFAULT_TIMEOUT, 1), s[0])
        assertEquals(null, (s[1] as UiRawStep.ClickAt).window)
        assertEquals(UiRawStep.TypeFocused("Demo", true, UiScript.DEFAULT_TIMEOUT, 3), s[2])
        assertEquals(UiRawStep.Shot("after-typing", 4), s[3])
    }

    @Test
    fun PointsAndShots_Errors_NameTheLine() {
        assertTrue(error("""{"op":"click","window":"a","x":1}""").contains("'x' and 'y' in pixels"))
        assertTrue(error("""{"op":"click","window":"a","path":"a/b"}""").contains("not both"))
        assertTrue(error("""{"op":"shot","name":"../x"}""").contains("'name' is a letter"))
        assertTrue(error("""{"op":"shot","name":"5s"}""").contains("'name' is a letter"))
        val twice = """{"op":"shot","name":"a"}""" + "\n" + """{"op":"shot","name":"a"}"""
        assertTrue(error(twice).startsWith("line 2: another shot"))
    }

    @Test
    fun JobInATypedText_IsTheJobsFolder_AndFailsWithoutOne() {
        val script = UiScript.parse("""{"op":"type","text":"{job}/games"}""")
        val typed = EditorScript.inJob(script, "C:\\jobs\\1").steps.single() as UiRawStep.TypeFocused
        assertEquals("C:\\jobs\\1/games", typed.text)
        assertThrows<UiScriptException> { EditorScript.inJob(script, null) }
    }
}
