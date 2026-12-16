package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.imgui.theme.ThemeLibrary
import com.pafoid.skate.editor.settings.AppearanceSettings
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.ImGuiIO
import imgui.assertion.ImAssertCallback
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.extension.AfterEachCallback
import org.junit.jupiter.api.extension.BeforeEachCallback
import org.junit.jupiter.api.extension.ExtensionContext
import java.io.File

/**
 * The headless ImGui context the editor render tests share. [open] creates a context with the editor's font
 * (text plus merged icons), a display size and a 60 Hz frame; [close] destroys it and puts back the
 * [ImGuiStyleManager] state a test may have changed, so the next test starts from the defaults.
 */
object ImGuiTestHarness {

    private val fontBytes: ByteArray by lazy {
        ImGuiTestHarness::class.java.getResourceAsStream(Assets.Fonts.FONTS_FILE)!!.readAllBytes()
    }

    /**
     * @param themes load the project's theme library (`assets/themes`) so [theme] resolves to a real theme.
     * @param theme a saved theme id to apply (`"dark"`), or null to keep ImGui's own style.
     * @param asserts collects ImGui's assertions as `"<assertion> (<file>:<line>)"` instead of aborting.
     */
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

    /** Routes ImGui's assertions of the current context into [asserts]. */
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
        ImGui.destroyContext()
    }

    /** [open], run [body], then [close], also when [body] throws. */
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

    /**
     * [open] before each test, [close] after it:
     * `@JvmField @RegisterExtension val imGuiContext = ImGuiTestHarness.PerTest(theme = "dark")`.
     * It opens before the class's own `@BeforeEach` methods run and closes after its `@AfterEach` methods.
     */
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

    /** One ImGui frame around [body]. */
    inline fun frame(body: () -> Unit) {
        ImGui.newFrame()
        body()
        ImGui.render()
    }

    /**
     * One frame with one window named [name], placed at ([x], [y]) and sized [width] x [height] when they are given,
     * else where and as large as ImGui puts it.
     */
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

/**
 * A relaxed [StringManager] for inspector tests. It shows each key it is asked for, wrapped as `!!key!!` when
 * [marked], records it in [requested], and answers [known] to `hasString`.
 */
fun keyStrings(requested: MutableCollection<String>, known: Boolean = true, marked: Boolean = false): StringManager =
    mockk<StringManager>(relaxed = true) {
        val show = { key: String -> requested += key; if (marked) "!!$key!!" else key }
        every { getString(any()) } answers { show(firstArg()) }
        every { getString(any(), *anyVararg()) } answers { show(firstArg()) }
        every { hasString(any()) } returns known
    }
