package com.pafoid.skate.editor.settings

import com.pafoid.skate.editor.imgui.data.Style
import kotlinx.serialization.Serializable
import org.joml.Vector2f

@Serializable
data class Spacing(
    val windowPaddingX: Float,
    val windowPaddingY: Float,
    val framePaddingX: Float,
    val framePaddingY: Float,
    val itemSpacingX: Float,
    val itemSpacingY: Float,
) {
    fun sanitized() = Spacing(
        windowPaddingX.coerceIn(MIN, MAX), windowPaddingY.coerceIn(MIN, MAX),
        framePaddingX.coerceIn(MIN, MAX), framePaddingY.coerceIn(MIN, MAX),
        itemSpacingX.coerceIn(MIN, MAX), itemSpacingY.coerceIn(MIN, MAX),
    )

    companion object {
        const val MIN = 0f
        const val MAX = 24f
    }
}

private val COMFORTABLE_SPACING = Spacing(10f, 8f, 8f, 5f, 8f, 6f)

enum class Density(val labelKey: String, val spacing: Spacing?) {
    THEME("settings.editor.interface.density.theme", null),
    COMPACT("settings.editor.interface.density.compact", Spacing(6f, 6f, 4f, 2f, 6f, 3f)),
    COMFORTABLE("settings.editor.interface.density.comfortable", COMFORTABLE_SPACING),
    SPACIOUS("settings.editor.interface.density.spacious", Spacing(14f, 12f, 12f, 7f, 12f, 9f)),
    CUSTOM("settings.editor.interface.density.custom", null),
}

@Serializable
data class AppearanceSettings(
    val density: Density = Density.COMFORTABLE,
    val custom: Spacing = COMFORTABLE_SPACING,
    val rounding: Float? = null,
) {
    val spacing: Spacing? get() = if (density == Density.CUSTOM) custom else density.spacing

    fun withDensity(density: Density): AppearanceSettings = copy(density = density, custom = density.spacing ?: custom)

    fun withCustom(themeSpacing: Spacing, change: (Spacing) -> Spacing): AppearanceSettings =
        copy(density = Density.CUSTOM, custom = change(spacing ?: themeSpacing).sanitized())

    fun sanitized() = copy(custom = custom.sanitized(), rounding = rounding?.coerceIn(MIN_ROUNDING, MAX_ROUNDING))

    companion object {
        const val MIN_ROUNDING = 0f
        const val MAX_ROUNDING = 12f

        val THEME_ONLY = AppearanceSettings(density = Density.THEME)

        fun spacingOf(style: Style) = Spacing(
            style.windowPadding.x, style.windowPadding.y, style.framePadding.x, style.framePadding.y,
            style.itemSpacing.x, style.itemSpacing.y,
        )

        fun apply(style: Style, appearance: AppearanceSettings): Style {
            val spacing = appearance.spacing
            return style.copy(
                rounding = appearance.rounding ?: style.rounding,
                windowPadding = spacing?.let { Vector2f(it.windowPaddingX, it.windowPaddingY) } ?: style.windowPadding,
                framePadding = spacing?.let { Vector2f(it.framePaddingX, it.framePaddingY) } ?: style.framePadding,
                itemSpacing = spacing?.let { Vector2f(it.itemSpacingX, it.itemSpacingY) } ?: style.itemSpacing,
            )
        }
    }
}
