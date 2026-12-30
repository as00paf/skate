package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.imgui.components.InspectorLabels
import com.pafoid.skate.editor.imgui.theme.ThemeLibrary
import com.pafoid.skate.editor.settings.AppearanceSettings
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.testing.orFail
import imgui.ImGui
import imgui.ImGuiIO
import imgui.assertion.ImAssertCallback
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.extension.AfterEachCallback
import org.junit.jupiter.api.extension.BeforeEachCallback
import org.junit.jupiter.api.extension.ExtensionContext
import java.io.File

object ImGuiTestHarness {

    private val fontBytes: ByteArray by lazy {
        ImGuiTestHarness::class.java.getResourceAsStream(Assets.Fonts.FONTS_FILE).orFail().readAllBytes()
    }

    fun open(
        width: Float = 1600f,
        height: Float = 1000f,
        themes: Boolean = true,
        theme: String? = null,
        asserts: MutableList<String>? = null,
    ): ImGuiIO {
        ImGui.createContext()
        if (asserts != null) collectAsserts(asserts)
        val io = ImGui.getIO()
        io.iniFilename = null
        io.loadFonts(fontBytes)
        io.setDisplaySize(width, height)
        io.deltaTime = 1f / 60f
        ImGuiStyleManager.invalidate()
        if (themes) ImGuiStyleManager.library = ThemeLibrary.load(File(Assets.Themes.DIR))
        theme?.let { ImGuiStyleManager.sync(it) }
        return io
    }

    fun collectAsserts(asserts: MutableList<String>) {
        ImGui.setAssertCallback(object : ImAssertCallback() {
            override fun imAssertCallback(assertion: String, line: Int, file: String) {
                asserts += "$assertion ($file:$line)"
            }
        })
    }

    fun close() {
        ImGuiStyleManager.uiScale = { 1f }
        ImGuiStyleManager.appearance = { AppearanceSettings.THEME_ONLY }
        ImGuiStyleManager.library = ThemeLibrary(emptyList())
        ModalPriority.reset()
        ImGui.destroyContext()
    }

    @Suppress("LongParameterList")
    inline fun <T> use(
        width: Float = 1600f,
        height: Float = 1000f,
        themes: Boolean = true,
        theme: String? = null,
        asserts: MutableList<String>? = null,
        body: () -> T,
    ): T {
        open(width, height, themes, theme, asserts)
        try {
            return body()
        } finally {
            close()
        }
    }

    class PerTest(
        private val width: Float = 1600f,
        private val height: Float = 1000f,
        private val themes: Boolean = true,
        private val theme: String? = null,
        private val asserts: MutableList<String>? = null,
    ) : BeforeEachCallback, AfterEachCallback {
        override fun beforeEach(context: ExtensionContext) {
            open(width, height, themes, theme, asserts)
        }

        override fun afterEach(context: ExtensionContext) = close()
    }

    inline fun frame(body: () -> Unit) {
        ImGui.newFrame()
        body()
        ImGui.render()
    }

    @Suppress("LongParameterList")
    inline fun windowFrame(
        name: String,
        x: Float = Float.NaN,
        y: Float = Float.NaN,
        width: Float = Float.NaN,
        height: Float = Float.NaN,
        body: () -> Unit,
    ) = frame {
        if (!x.isNaN()) ImGui.setNextWindowPos(x, y)
        if (!width.isNaN()) ImGui.setNextWindowSize(width, height)
        ImGui.begin(name)
        body()
        ImGui.end()
    }
}

fun drawnRows(draw: () -> Unit): List<String> {
    UiProbe.active = true
    try {
        draw()
        UiProbe.endFrame()
        return UiProbe.lastFrame.map { it.node.text }
    } finally {
        UiProbe.active = false
    }
}

private fun onlyComparesLabels(): Boolean = StackWalker.getInstance().walk { frames ->
    frames.anyMatch {
        it.className == InspectorLabels::class.java.name && it.methodName == InspectorLabels::sharedPrefix.name
    }
}

fun keyStrings(requested: MutableCollection<String>, known: Boolean = true, marked: Boolean = false): StringManager =
    mockk<StringManager>(relaxed = true) {
        val show = { key: String ->
            if (!onlyComparesLabels()) {
                requested += key
            }
            if (marked) "!!$key!!" else key
        }
        every { getString(any()) } answers { show(firstArg()) }
        every { getString(any(), *anyVararg()) } answers { show(firstArg()) }
        every { hasString(any()) } returns known
    }
