package com.pafoid.skate.editor.ui.windows.scripting

import com.pafoid.skate.editor.scripting.SignatureHints
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.scripting.completion.ApiCompletionProvider
import com.pafoid.skate.engine.scripting.completion.LanguageProfiles
import com.pafoid.skate.testing.orFail
import imgui.ImGui
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.concurrent.Executor

/** Typing an API call's `(` in the script editor shows the engine's SignatureHelp above the caret. */
class SignatureHintWidgetTest {
    private val provider = ApiCompletionProvider(LanguageProfiles.KOTLIN)
    private val direct = Executor { it.run() }

    @BeforeEach
    fun setup() {
        ImGui.createContext()
        val io = ImGui.getIO()
        io.iniFilename = null
        io.fonts.addFontDefault()
        io.fonts.build()
        io.setDisplaySize(1600f, 1000f)
        io.deltaTime = 1f / 60f
    }

    @AfterEach
    fun teardown() = ImGui.destroyContext()

    private fun strings(locale: String) = StringManager(mockk(relaxed = true), locale).apply { loadStrings(Assets.Strings.EDITOR_STRINGS) }

    /** One editor frame: the hint controller follows the document, then the widget draws above the caret. */
    private fun frame(hints: SignatureHints, widget: SignatureHintWidget, text: String, caret: Int) {
        ImGui.newFrame()
        ImGui.begin("Script Editor")
        hints.update("Scripts/player.kts", text, caret)
        widget.render(hints.current, 200f, 300f)
        ImGui.end()
        ImGui.render()
    }

    /** Types [typed] at the end of [before] (followed by [after]) the way the editor does: char callback, then a frame. */
    private fun type(hints: SignatureHints, widget: SignatureHintWidget, before: String, typed: String, after: String = ""): String {
        var text = before
        for (c in typed) {
            text += c
            hints.typed(c)
            frame(hints, widget, text + after, text.length)
        }
        return text
    }

    @Test
    fun TypingOpenParen_ShowsTheApiSignatureWithTheActiveParameter() {
        val hints = SignatureHints({ provider }, direct)
        val widget = SignatureHintWidget(strings("en"))
        val prefix = "onCreate { ctx -> ctx.events.on"

        frame(hints, widget, "$prefix }", prefix.length)
        assertTrue(widget.lastShown.isEmpty(), "no hint before '('")

        // Bracket auto-close puts ')' after the caret.
        val afterParen = type(hints, widget, prefix, "(", ") }")
        assertEquals(
            listOf("fun on(name: String, handler: (Any?) -> Unit): Unit", "Parameter 1 of 2"),
            widget.lastShown.filterNot { it.startsWith("Subscribes") || it == hints.current?.documentation },
        )
        assertEquals(
            "name: String",
            hints.current.orFail().label.substring(SignatureHints.activeRange(hints.current.orFail()).orFail()),
        )

        type(hints, widget, "$afterParen\"jump\"", ",", ") }")
        assertEquals(1, hints.current.orFail().activeParameter)
        assertTrue("Parameter 2 of 2" in widget.lastShown)
        assertEquals(
            "handler: (Any?) -> Unit",
            hints.current.orFail().label.substring(SignatureHints.activeRange(hints.current.orFail()).orFail()),
        )
    }

    @Test
    fun LeavingTheCall_HidesTheHint() {
        val hints = SignatureHints({ provider }, direct)
        val widget = SignatureHintWidget(strings("en"))
        val text = type(hints, widget, "onCreate { ctx -> ctx.scene.find", "(", ") }")
        assertTrue(widget.lastShown.isNotEmpty())

        frame(hints, widget, "$text) }", text.length + 1) // caret after ')'
        assertNull(hints.current)
        assertFalse(hints.isTracking)
        assertTrue(widget.lastShown.isEmpty())
    }

    @Test
    fun Escape_DismissesAndCtrlShiftSpaceReopens() {
        val hints = SignatureHints({ provider }, direct)
        val widget = SignatureHintWidget(strings("en"))
        val text = type(hints, widget, "onCreate { ctx -> ctx.scene.find", "(", ") }")
        hints.dismiss()
        frame(hints, widget, "$text) }", text.length)
        assertTrue(widget.lastShown.isEmpty())

        hints.invoke()
        frame(hints, widget, "$text) }", text.length)
        assertEquals("fun find(name: String): ScriptEntity?", widget.lastShown.first())
    }

    @Test
    fun PlainParenthesis_ShowsNothing() {
        val hints = SignatureHints({ provider }, direct)
        val widget = SignatureHintWidget(strings("en"))
        type(hints, widget, "val x = ", "(", ")")
        assertNull(hints.current)
        assertTrue(widget.lastShown.isEmpty())
    }

    @Test
    fun UnqualifiedCall_FallsBackToCompletionSignatures() {
        val hints = SignatureHints({ provider }, direct)
        val text = "onUpdate("
        hints.typed('(')
        hints.update("a.kts", text, text.length, mapOf("onUpdate" to "fun onUpdate(block: (ScriptContext, Float) -> Unit)"))
        assertEquals(listOf("block: (ScriptContext, Float) -> Unit"), hints.current.orFail().parameters)
    }

    @Test
    fun ParameterPosition_IsTranslated() {
        val hints = SignatureHints({ provider }, direct)
        val widget = SignatureHintWidget(strings("fr"))
        type(hints, widget, "onCreate { ctx -> ctx.scene.find", "(", ") }")
        assertTrue("Paramètre 1 sur 1" in widget.lastShown, widget.lastShown.toString())
    }
}
