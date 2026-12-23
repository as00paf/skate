package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.Range
import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Vector4f
import kotlin.math.abs
import kotlin.jvm.Transient as JvmTransient

/**
 * A one-line text field the player types into: a name, a seed, a chat line. With keyboard focus it takes typed
 * text and Backspace, and Enter submits. Gamepad confirm (A), or a click on the field while it has the focus, opens
 * the on-screen keyboard ([UiOnScreenKeyboard]). [text] is what the player typed, not a string key; the field shows
 * [placeholderKey] while it is empty, in [textColor] at [PLACEHOLDER_ALPHA].
 */
@Serializable
class UITextInputComponent(
    var text: String = "",
    var placeholderKey: String = "",
    @Range(min = 1.0, max = MAX_LENGTH_LIMIT.toDouble()) var maxLength: Int = 24,
    @Range(min = 1.0) var fontSize: Float = 32f,
    @Contextual var fieldColor: Vector4f = Vector4f(0.08f, 0.08f, 0.1f, 0.9f),
    @Contextual var textColor: Vector4f = Vector4f(1f, 1f, 1f, 1f),
) : Component() {
    /**
     * True while typed text goes to this field (it holds the focus), also after mouse use when the focus outline
     * hides; the field then shows a caret. Set by the input system.
     */
    @Transient
    @JvmTransient
    var typing: Boolean = false

    /** The open on-screen keyboard's cursor; null while it is closed. Set by the input system. */
    @Transient
    @JvmTransient
    var keyboard: UiKeyboardState? = null

    /** Called after each change the player makes, with the new text. */
    @Transient
    @JvmTransient
    var onChanged: ((String) -> Unit)? = null

    /** Called when the player submits: Enter, or Done on the on-screen keyboard. */
    @Transient
    @JvmTransient
    var onSubmitted: ((String) -> Unit)? = null

    val keyboardOpen: Boolean get() = keyboard != null

    /** Sets [text] to [value] on one line, clipped to [maxLength], and calls [onChanged] when it changed. */
    fun setTextFromUser(value: String) {
        val clipped = UiTextEditing.clip(value, maxLength)
        if (clipped != text) {
            text = clipped
            onChanged?.invoke(clipped)
        }
    }

    companion object {
        const val MAX_LENGTH_LIMIT = 256

        /** Opacity of the placeholder relative to [textColor]. */
        const val PLACEHOLDER_ALPHA = 0.45f
    }
}

/** Pure text edits of a [UITextInputComponent]; lengths count code points, so an emoji is one character. */
object UiTextEditing {
    /** [text] then [typed], dropping control characters and whatever goes past [maxLength]. */
    fun type(text: String, typed: String, maxLength: Int): String =
        if (typed.isEmpty()) text else clip(text + typed, maxLength)

    /** [text] without its line breaks and other control characters. */
    fun oneLine(text: String): String =
        if (text.none(Char::isISOControl)) text else text.filterNot(Char::isISOControl)

    /** [text] without its last character (a surrogate pair goes as one). */
    fun erase(text: String): String =
        if (text.isEmpty()) text else text.substring(0, text.offsetByCodePoints(text.length, -1))

    /** The first [maxLength] characters of [text], on [oneLine]. */
    fun clip(text: String, maxLength: Int): String {
        val line = oneLine(text)
        val max = maxLength.coerceAtLeast(0)
        if (line.codePointCount(0, line.length) <= max) return line
        return line.substring(0, line.offsetByCodePoints(0, max))
    }
}

/** What a key of the on-screen keyboard does. */
enum class UiKeyAction {
    CHAR, SPACE, DELETE, CASE, DONE;

    /** String key of the label for the keys that are not a character. */
    val labelKey: String? get() = when (this) {
        CHAR -> null
        SPACE -> "ui.keyboard.space"
        DELETE -> "ui.keyboard.delete"
        CASE -> "ui.keyboard.case"
        DONE -> "ui.keyboard.done"
    }
}

/** One key: [col] and [span] are in grid columns ([UiOnScreenKeyboard.COLUMNS] per row). */
data class UiKey(val action: UiKeyAction, val char: Char, val col: Int, val span: Int = 1)

/** Cursor of an open on-screen keyboard: the key at [index] of [row], and the letter case. */
class UiKeyboardState(var row: Int = 0, var index: Int = 0, var lowerCase: Boolean = false)

/** What pressing a key (or clicking around the keyboard) did, for the input system. */
enum class UiKeyResult {
    EDITED, NONE,

    /** Done: close the keyboard and submit. */
    CLOSED,

    /** A click away from the keyboard and its field: close without submitting. */
    DISMISSED,
}

/**
 * The gamepad's on-screen keyboard: letters, digits and a few signs on a grid, then Case, Space, Delete and Done.
 * The d-pad or stick moves the cursor, confirm presses the key. All of it is pure, so it is tested without a window.
 */
object UiOnScreenKeyboard {
    const val COLUMNS = 10

    /** Size of the keyboard panel in canvas units, before it shrinks to fit a narrow canvas. */
    const val WIDTH = 900f
    const val ROW_HEIGHT = 72f
    const val PADDING = 12f

    val rows: List<List<UiKey>> = listOf("ABCDEFGHIJ", "KLMNOPQRST", "UVWXYZ-_.'", "0123456789").map { row ->
        row.mapIndexed { i, c -> UiKey(UiKeyAction.CHAR, c, i) }
    } + listOf(listOf(
        UiKey(UiKeyAction.CASE, ' ', 0, 2),
        UiKey(UiKeyAction.SPACE, ' ', 2, 4),
        UiKey(UiKeyAction.DELETE, ' ', 6, 2),
        UiKey(UiKeyAction.DONE, ' ', 8, 2),
    ))

    fun keyAt(state: UiKeyboardState): UiKey {
        val row = rows[state.row.coerceIn(0, rows.size - 1)]
        return row[state.index.coerceIn(0, row.size - 1)]
    }

    /** Left and right wrap inside the row; up and down go to the key over the same column, wrapping top to bottom. */
    fun move(state: UiKeyboardState, direction: UiDirection) {
        val row = rows[state.row]
        when (direction) {
            UiDirection.LEFT -> state.index = (state.index - 1 + row.size) % row.size
            UiDirection.RIGHT -> state.index = (state.index + 1) % row.size
            UiDirection.UP, UiDirection.DOWN -> {
                val key = row[state.index]
                val center = key.col + key.span / 2f
                val delta = if (direction == UiDirection.DOWN) 1 else -1
                state.row = (state.row + delta + rows.size) % rows.size
                state.index = indexAtColumn(rows[state.row], center)
            }
        }
    }

    private fun indexAtColumn(row: List<UiKey>, column: Float): Int {
        val i = row.indexOfFirst { column >= it.col && column < it.col + it.span }
        return if (i >= 0) i else row.indices.minBy { abs(row[it].col + row[it].span / 2f - column) }
    }

    /** The character a CHAR key types in the current case. */
    fun charOf(key: UiKey, lowerCase: Boolean): Char = if (lowerCase) key.char.lowercaseChar() else key.char

    /** Applies [key] to [field]: types, erases, toggles the case, or closes the keyboard and submits on Done. */
    fun press(field: UITextInputComponent, state: UiKeyboardState, key: UiKey): UiKeyResult = when (key.action) {
        UiKeyAction.CHAR -> type(field, charOf(key, state.lowerCase).toString())
        UiKeyAction.SPACE -> type(field, " ")
        UiKeyAction.DELETE -> edit(field, UiTextEditing.erase(field.text))
        UiKeyAction.CASE -> { state.lowerCase = !state.lowerCase; UiKeyResult.NONE }
        UiKeyAction.DONE -> UiKeyResult.CLOSED
    }

    private fun type(field: UITextInputComponent, typed: String) =
        edit(field, UiTextEditing.type(field.text, typed, field.maxLength))

    private fun edit(field: UITextInputComponent, value: String): UiKeyResult {
        val before = field.text
        field.setTextFromUser(value)
        return if (field.text != before) UiKeyResult.EDITED else UiKeyResult.NONE
    }

    /** The keyboard panel in canvas units: centered at the bottom of [root], as wide as [WIDTH] allows. */
    fun panelRect(root: UiRectF): UiRectF {
        val w = minOf(WIDTH, root.w)
        val h = minOf(rows.size * ROW_HEIGHT + 2 * PADDING, root.h)
        return UiRectF(root.x + (root.w - w) / 2f, root.y + root.h - h, w, h)
    }

    /** Every key with its rect inside [panel] (canvas units), row by row. */
    fun keyRects(panel: UiRectF): List<Pair<UiKey, UiRectF>> {
        val cellW = (panel.w - 2 * PADDING) / COLUMNS
        val cellH = (panel.h - 2 * PADDING) / rows.size
        val gap = minOf(4f, cellW / 8f, cellH / 8f)
        return rows.flatMapIndexed { r, row ->
            row.map { key ->
                key to UiRectF(
                    panel.x + PADDING + key.col * cellW + gap / 2f,
                    panel.y + PADDING + r * cellH + gap / 2f,
                    key.span * cellW - gap,
                    cellH - gap,
                )
            }
        }
    }

    /** Row and index of the key under ([x], [y]) in canvas units, or null. */
    fun hit(panel: UiRectF, x: Float, y: Float): Pair<Int, Int>? {
        keyRects(panel).forEach { (key, rect) ->
            if (rect.contains(x, y)) {
                val r = rows.indexOfFirst { key in it }
                return r to rows[r].indexOf(key)
            }
        }
        return null
    }
}
