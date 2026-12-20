package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/** The Animator window's combos and headers are reported to UiProbe, so UI scripts and screenshots reach them. */
class UiProbeAnimatorCoverageGuardTest {
    private val animation = File("src/main/kotlin/com/pafoid/skate/editor/ui/windows/animation").absoluteFile
    private val animatorFiles = listOf("AnimatorWindow.kt", "AnimatorInspector.kt", "AnimatorStateInspector.kt")
    private val headerFiles = listOf("AnimationCleanupTools.kt", "VideoToAnimationWindow.kt")
    private val rawCombo = Regex("""ImGui\.beginCombo\((ui\.labeled|strings\.label|"lbl\.)""")
    private val rawHeader = Regex("""(?<!M)ImGui\.collapsingHeader\(""")

    private fun text(name: String) = File(animation, name).readText()

    @Test
    fun AnimatorCombos_AreReportedToUiProbe() {
        val raw = animatorFiles.filter { rawCombo.containsMatchIn(text(it)) }
        assertTrue(raw.isEmpty(), "Labelled combos must use MImGui.combo: $raw")
        val used = animatorFiles.sumOf { Regex("""MImGui\.combo\(""").findAll(text(it)).count() }
        assertTrue(used >= 5, "Animator combos (controller, default state, clip, parameter, IK) must be probed: $used")
    }

    @Test
    fun AnimationHeaders_AreReportedToUiProbe() {
        val raw = headerFiles.filter { rawHeader.containsMatchIn(text(it)) }
        assertTrue(raw.isEmpty(), "Collapsing headers must use MImGui.collapsingHeader: $raw")
    }
}
