package com.pafoid.skate.editor.automation

import imgui.ImGui
import java.util.Locale

/**
 * The items the editor drew in the last frame, for the UI automation driver ([UiScriptRunner]). The shared widget
 * helpers (rows, menus, dialog buttons, settings categories, combo entries) report their item right after drawing it;
 * windows, menus and popups open a [scope] around what they draw.
 *
 * Inert unless a script runs: with [active] false every call returns after one check, without touching ImGui.
 */
@Suppress("TooManyFunctions") // One small entry point per kind of reported item.
object UiProbe {
    private const val REVEAL_ALIGN = 0.5f

    /** The last item's rect and visibility; ImGui's in the editor, a fake in tests. */
    fun interface ItemRect {
        fun read(): UiItem

        companion object {
            val IMGUI = ItemRect {
                UiItem(
                    emptyList(), UiNode.of(null), ImGui.getItemRectMinX(), ImGui.getItemRectMinY(),
                    ImGui.getItemRectMaxX(), ImGui.getItemRectMaxY(), ImGui.isItemVisible(),
                )
            }

            val IMGUI_WINDOW = ItemRect {
                val x = ImGui.getWindowPosX()
                val y = ImGui.getWindowPosY()
                val right = x + ImGui.getWindowSizeX()
                UiItem(emptyList(), UiNode.of(null), x, y, right, y + ImGui.getWindowSizeY(), visible = false)
            }
        }
    }

    /** On while a script runs; switching it off drops everything recorded. */
    @Volatile
    var active: Boolean = false
        set(value) {
            field = value
            if (!value) {
                lastFrame = emptyList()
                reveal = null
                endFrame(force = true)
            }
        }

    var rect: ItemRect = ItemRect.IMGUI

    var windowRect: ItemRect = ItemRect.IMGUI_WINDOW

    /** Scrolls the window being drawn to the item just drawn; ImGui's in the editor, a fake in tests. */
    var scroller: Runnable = Runnable { ImGui.setScrollHereY(REVEAL_ALIGN) }

    /** The item the running script waits for below the fold: while it draws clipped, the view scrolls to it. */
    @Volatile
    var reveal: UiPath? = null

    private val scopes = ArrayList<UiNode>()
    private var drawing = ArrayList<UiItem>()

    /** Everything reported during the last whole frame. */
    var lastFrame: List<UiItem> = emptyList()
        private set

    /** The row label set by [row] and the value set by [rowValue], reported with the row's control. */
    private var pendingRow: UiNode? = null
    private var pendingValue: String? = null

    /** Closes the frame that was drawing: its items become [lastFrame]. Called before each new ImGui frame. */
    fun endFrame(force: Boolean = false) {
        if (!active && !force) return
        if (active) lastFrame = drawing
        drawing = ArrayList()
        scopes.clear()
        pendingRow = null
        pendingValue = null
    }

    inline fun <T> scope(key: String?, text: String = key.orEmpty(), block: () -> T): T {
        if (!active) return block()
        push(key, text)
        try {
            return block()
        } finally {
            pop()
        }
    }

    /** Opens a scope until [pop]; [scope] does both around a block. */
    fun push(key: String?, text: String = key.orEmpty()) {
        if (active) scopes += UiNode.of(key, text)
    }

    fun pop() {
        if (active && scopes.isNotEmpty()) scopes.removeAt(scopes.lastIndex)
    }

    /**
     * Reports the item ImGui drew last, under the current scopes; [alsoKey] is a second stable name, [value] the state
     * it shows (`on`, `play`, a header's `open`), for `expect`. With [inRow] it is a part of the current [row] (a
     * vector's X field), reported under the row: scripts find it as `.../<row>/<key>`; outside a row, nothing.
     */
    fun item(
        key: String?,
        text: String = key.orEmpty(),
        alsoKey: String? = null,
        value: String? = null,
        inRow: Boolean = false,
    ) {
        if (!active) return
        val scope = if (inRow) scopes + (pendingRow ?: return) else scopes.toList()
        record(scope, UiNode(listOfNotNull(key, alsoKey), text), value)
    }

    /** Reports the item ImGui drew last in an open popup (a combo's entry): scripts find it as `popup/<text>`. */
    fun popupItem(text: String, key: String? = null) {
        if (active) record(listOf(UiNode.of(UiPath.POPUP)), UiNode.of(key, text))
    }

    private fun record(scope: List<UiNode>, node: UiNode, value: String? = null) {
        val item = rect.read().copy(scope = scope, node = node, value = value)
        drawing += item
        if (!item.visible && reveal?.matches(item) == true) scroller.run()
    }

    /** An open modal named [key] (its scope key) drew this frame: scripts may not click what it covers. */
    fun modal(key: String) {
        if (active) drawing += UiItem(listOf(UiNode.of(key)), UiNode.of(UiNode.MODAL), 0f, 0f, 0f, 0f)
    }

    fun window(key: String) {
        if (active) drawing += windowRect.read().copy(scope = scopes + UiNode.of(key), node = UiNode.of(UiNode.WINDOW))
    }

    /** A labelled row starts: its control is reported under the row's label by [rowControl]. */
    fun row(key: String?, label: String) {
        if (!active) return
        pendingRow = UiNode.of(key, label)
        pendingValue = null
    }

    /** The value the current row's control shows (a combo's choice), for `expect`. */
    fun rowValue(text: String) {
        if (active) pendingValue = text
    }

    /** Reports the item ImGui drew last as the current row's control, once per row. */
    fun rowControl() {
        val row = pendingRow?.takeIf { active } ?: return
        record(scopes.toList(), row, pendingValue)
        pendingRow = null
        pendingValue = null
    }
}

/** A float as ImGui's drag fields show it (`%.3f`), for `expect`. */
fun uiNumber(value: Float): String = String.format(Locale.ROOT, "%.3f", value)
