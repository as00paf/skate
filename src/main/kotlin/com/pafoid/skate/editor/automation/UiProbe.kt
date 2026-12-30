package com.pafoid.skate.editor.automation

import imgui.ImGui
import java.util.Locale

@Suppress("TooManyFunctions")
object UiProbe {
    private const val REVEAL_ALIGN = 0.5f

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

    var scroller: Runnable = Runnable { ImGui.setScrollHereY(REVEAL_ALIGN) }

    @Volatile
    var reveal: UiPath? = null

    private val scopes = ArrayList<UiNode>()
    private var drawing = ArrayList<UiItem>()

    var lastFrame: List<UiItem> = emptyList()
        private set

    private var pendingRow: UiNode? = null
    private var pendingValue: String? = null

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

    fun push(key: String?, text: String = key.orEmpty()) {
        if (active) scopes += UiNode.of(key, text)
    }

    fun pop() {
        if (active && scopes.isNotEmpty()) scopes.removeAt(scopes.lastIndex)
    }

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

    fun popupItem(text: String, key: String? = null) {
        if (active) record(listOf(UiNode.of(UiPath.POPUP)), UiNode.of(key, text))
    }

    private fun record(scope: List<UiNode>, node: UiNode, value: String? = null) {
        val item = rect.read().copy(scope = scope, node = node, value = value)
        drawing += item
        if (!item.visible && reveal?.matches(item) == true) scroller.run()
    }

    fun currentScope(): List<UiNode> = scopes.toList()

    fun closedRow(row: UiItem) {
        if (active) drawing += row
    }

    fun modal(key: String) {
        if (active) drawing += UiItem(listOf(UiNode.of(key)), UiNode.of(UiNode.MODAL), 0f, 0f, 0f, 0f)
    }

    fun window(key: String) {
        if (active) drawing += windowRect.read().copy(scope = scopes + UiNode.of(key), node = UiNode.of(UiNode.WINDOW))
    }

    fun row(key: String?, label: String) {
        if (!active) return
        pendingRow = UiNode.of(key, label)
        pendingValue = null
    }

    fun rowValue(text: String) {
        if (active) pendingValue = text
    }

    fun rowControl() {
        val row = pendingRow?.takeIf { active } ?: return
        record(scopes.toList(), row, pendingValue)
        pendingRow = null
        pendingValue = null
    }
}

fun uiNumber(value: Float): String = String.format(Locale.ROOT, "%.3f", value)
