package com.pafoid.skate.editor.animation.mocap

import com.pafoid.skate.editor.imgui.EnumLabels
import com.pafoid.skate.engine.animation.ik.IkPreset
import com.pafoid.skate.engine.animation.mocap.Smoothing
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.components.IkChainKind
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * ANI-38 (QA-20 gap): the editor surfaces of retargeting (the humanoid bone slots of the IkSetup inspector, the
 * Video to Animation target rig and smoothing, the "no rig" failure) show translated text in English and French.
 * [EnumLabels] silently falls back to the raw enum name, so a missing key would not show as `!!key!!`: checked here.
 */
class RetargetUiTranslationTest {
    private fun table(lang: String) = StringManager(mockk(relaxed = true), lang).apply { loadStrings(Assets.Strings.EDITOR_STRINGS) }

    private val keys: List<String> =
        (HumanoidBone.entries + IkChainKind.entries + IkPreset.entries).map(EnumLabels::key) +
            Smoothing.entries.map { "lbl.mocap.smoothing.${it.name.lowercase()}" } +
            listOf("lbl.mocap.target.skater", "lbl.mocap.target.selected", NO_RIG)

    @Test
    fun RetargetLabels_ExistInEnglishAndFrench() {
        for (lang in listOf("en", "fr")) {
            val strings = table(lang)
            val missing = keys.filterNot(strings::hasString)
            assertTrue(missing.isEmpty(), "missing in $lang: $missing")
        }
        assertTrue(TargetRig.entries.size == 2, "a new TargetRig needs its lbl.mocap.target.* key above")
    }

    @Test
    fun BoneSlotLabels_AreReadableNotEnumNames() {
        val fr = table("fr")
        HumanoidBone.entries.forEach { assertNotEquals(it.name, EnumLabels.of(fr, it), "raw enum name shown for $it") }
        assertNotEquals(table("en").getString(NO_RIG), fr.getString(NO_RIG), "French text for the no-rig failure")
    }
}
