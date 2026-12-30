package com.pafoid.skate.editor.ui.windows.vcs

import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.editor.imgui.theme.ThemeColors
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.extension.RegisterExtension
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class BannerButtonTest {
    @JvmField
    @RegisterExtension
    val imGuiContext = ImGuiTestHarness.PerTest(theme = "dark")

    @ParameterizedTest
    @ValueSource(strings = ["en", "fr"])
    fun MergeBanner_KeepsAbortMergeInsideTheCommitDialog(language: String) {
        val strings = StringManager(mockk(relaxed = true), language)
        strings.loadStrings(Assets.Strings.EDITOR_STRINGS)
        val text = strings.getString("vcs.commit.merge_banner", "feature", "main")
        var textFits = true
        var right = 0f
        ImGuiTestHarness.windowFrame("commit", x = 0f, y = 0f, width = 900f, height = 600f) {
            textFits = ImGui.calcTextSize(text).x < ImGui.getContentRegionAvailX()
            bannerButton(ThemeColors.warning, text, strings.getString("vcs.popup.abort_merge"))
            right = ImGui.getItemRectMaxX()
        }
        assertTrue(!textFits && right <= 900f, "the button ends at $right")
    }
}
