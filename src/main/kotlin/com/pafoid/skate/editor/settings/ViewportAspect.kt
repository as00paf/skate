package com.pafoid.skate.editor.settings

import com.pafoid.skate.engine.launcher.GameView
import com.pafoid.skate.engine.ui.UiInsets
import kotlinx.serialization.Serializable
import kotlin.math.abs

/** A ratio the viewport can preview the game at; [id] is what the CLI, MCP and UI scripts use. */
@Serializable
enum class AspectPreset(val id: String, val ratio: Float, val phone: Boolean = false) {
    FREE("free", 0f),
    WIDE_16_9("16:9", 16f / 9f),
    WIDE_16_10("16:10", 16f / 10f),
    ULTRAWIDE_21_9("21:9", 21f / 9f),
    SUPERWIDE_32_9("32:9", 32f / 9f),
    CLASSIC_4_3("4:3", 4f / 3f),
    PORTRAIT_9_16("9:16", 9f / 16f, phone = true),
    PHONE_9_19_5("9:19.5", 9f / 19.5f, phone = true),
}

fun aspectPresetById(id: String): AspectPreset? =
    AspectPreset.entries.firstOrNull { it.id.equals(id.trim(), ignoreCase = true) }

/** The preset of [aspect] (width / height), or null when no preset has that ratio. */
fun aspectPresetMatching(aspect: Float): AspectPreset? =
    AspectPreset.entries.firstOrNull { it != AspectPreset.FREE && abs(it.ratio - aspect) < RATIO_TOLERANCE }

private const val RATIO_TOLERANCE = 0.001f

const val SIMULATED_NOTCH_PIXELS = 44

/** The image size inside [width] x [height] at [aspect] (0: the whole area): the game's letterbox rect. */
fun fitAspect(width: Int, height: Int, aspect: Float): Pair<Int, Int> {
    val rect = GameView.letterbox(width, height, aspect)
    return rect.width to rect.height
}

/**
 * The viewport's aspect preview, an editor view setting (editor settings, never the project). [preset] null follows
 * the project: its FIXED aspect when it has one, else the panel's own ratio. [simulateSafeArea] insets the game UI by
 * a notch on the long edge of the phone presets.
 */
@Serializable
data class ViewportAspect(val preset: AspectPreset? = null, val simulateSafeArea: Boolean = false) {
    /** Width / height the image is locked to, or 0 for the panel's own ratio. */
    fun aspect(projectLockedAspect: Float): Float = preset?.ratio ?: projectLockedAspect.coerceAtLeast(0f)

    /**
     * The inset of the simulated notch for an image of [width] x [height] pixels: only for a phone preset, or a
     * portrait project aspect when [preset] follows the project.
     */
    fun safeArea(width: Int, height: Int, notchPixels: Int = SIMULATED_NOTCH_PIXELS): UiInsets = when {
        !simulateSafeArea || !(preset?.phone ?: (height > width)) -> UiInsets.NONE
        height >= width -> UiInsets(top = notchPixels)
        else -> UiInsets(left = notchPixels)
    }
}

/** Where the viewport's aspect preview lives: the editor settings in the editor, the session for the CLI and MCP. */
interface ViewportAspectStore {
    var viewportAspect: ViewportAspect
}

class MemoryViewportAspectStore(override var viewportAspect: ViewportAspect = ViewportAspect()) : ViewportAspectStore
