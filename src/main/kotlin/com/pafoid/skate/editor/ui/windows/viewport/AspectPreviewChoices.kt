package com.pafoid.skate.editor.ui.windows.viewport

import com.pafoid.skate.editor.settings.AspectPreset
import com.pafoid.skate.editor.settings.ViewportAspect
import com.pafoid.skate.editor.settings.aspectPresetMatching
import java.util.Locale

/** The dropdown's choices, pure. */
object AspectPreviewChoices {
    /** The project's aspect first (null) when it has a FIXED one, then every preset. */
    fun entries(projectAspect: Float): List<AspectPreset?> =
        (if (projectAspect > 0f) listOf<AspectPreset?>(null) else emptyList()) + AspectPreset.entries

    fun isSelected(entry: AspectPreset?, current: AspectPreset?, projectAspect: Float): Boolean =
        entry == current || (projectAspect <= 0f && current == null && entry == AspectPreset.FREE)

    /** Free on an adaptive project is the project default, so the preview keeps following the project. */
    fun select(current: ViewportAspect, entry: AspectPreset?, projectAspect: Float): ViewportAspect =
        current.copy(preset = if (entry == AspectPreset.FREE && projectAspect <= 0f) null else entry)

    /** `16:9` for a preset's ratio, else the ratio to two decimals (`1.85`). */
    fun ratioText(aspect: Float): String =
        aspectPresetMatching(aspect)?.id ?: String.format(Locale.ROOT, "%.2f", aspect)
}
