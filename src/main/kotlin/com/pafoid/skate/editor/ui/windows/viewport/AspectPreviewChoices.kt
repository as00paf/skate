package com.pafoid.skate.editor.ui.windows.viewport

import com.pafoid.skate.editor.settings.AspectPreset
import com.pafoid.skate.editor.settings.ViewportAspect
import com.pafoid.skate.editor.settings.aspectPresetMatching
import java.util.Locale

object AspectPreviewChoices {
    fun entries(projectAspect: Float): List<AspectPreset?> =
        (if (projectAspect > 0f) listOf<AspectPreset?>(null) else emptyList()) + AspectPreset.entries

    fun isSelected(entry: AspectPreset?, current: AspectPreset?, projectAspect: Float): Boolean =
        entry == current || (projectAspect <= 0f && current == null && entry == AspectPreset.FREE)

    fun select(current: ViewportAspect, entry: AspectPreset?, projectAspect: Float): ViewportAspect =
        current.copy(preset = if (entry == AspectPreset.FREE && projectAspect <= 0f) null else entry)

    fun ratioText(aspect: Float): String =
        aspectPresetMatching(aspect)?.id ?: String.format(Locale.ROOT, "%.2f", aspect)
}
