package com.pafoid.skate.editor.ui.windows.animation

import com.pafoid.skate.editor.animation.controllereditor.AnimatorLayout
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.NumberFields
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.TrailingButtons
import com.pafoid.skate.editor.imgui.WindowHeader
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.textBuffer
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.animation.graph.ConditionOp
import com.pafoid.skate.engine.animation.graph.ParameterType
import com.pafoid.skate.engine.animation.graph.TransitionDef
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.flag.ImGuiSelectableFlags
import imgui.type.ImInt
import imgui.type.ImString
import kotlin.math.ceil
import kotlin.math.floor

class AnimatorUi(private val strings: StringManager) {

    private val texts = HashMap<String, ImString>()
    private val numbers = HashMap<String, FloatArray>()
    private var activeEdit: String? = null

    fun typeName(t: ParameterType) = strings.getString("lbl.animator_window.type.${t.name.lowercase()}")
    fun opName(op: ConditionOp) = strings.getString("lbl.animator_window.op.${op.name.lowercase()}")

    fun sentence(t: TransitionDef): String {
        val from = t.from ?: strings.getString("lbl.animator_window.any_state")
        val parts = t.conditions.map { c ->
            when (c.op) {
                ConditionOp.GREATER, ConditionOp.LESS, ConditionOp.EQUALS -> "${c.parameter} ${opName(c.op)} ${"%.2f".format(c.threshold)}"
                else -> "${c.parameter} ${opName(c.op)}"
            }
        } + listOfNotNull(if (t.hasExitTime) strings.getString("lbl.animator_window.at_exit", (t.exitTime * 100).toInt()) else null)
        val condition = if (parts.isEmpty()) strings.getString("lbl.animator_window.never") else parts.joinToString(strings.getString("lbl.animator_window.and"))
        return strings.getString("lbl.animator_window.sentence", from, t.to, condition, t.duration)
    }

    fun em(n: Float) = ImGui.getFontSize() * n

    fun rowRight() = ImGui.getWindowPosX() + ImGui.getWindowContentRegionMaxX()

    fun flow(width: Float) {
        if (TrailingButtons.fitsOnLine(ImGui.getItemRectMaxX(), width, ImGui.getStyle().itemSpacingX, rowRight())) ImGui.sameLine()
    }

    fun buttonWidth(label: String) = TrailingButtons.buttonWidth(ImGui.calcTextSize(label, true).x, ImGui.getStyle().framePaddingX)

    fun trailing(widths: List<Float>, fieldLabel: String? = null, maxField: Float = Float.MAX_VALUE): TrailingButtons.Row {
        val st = ImGui.getStyle()
        val labelText = fieldLabel?.let { ImGui.calcTextSize(it, true).x } ?: 0f
        val labelWidth = if (labelText > 0f) labelText + st.itemInnerSpacingX else 0f
        val available = floor(ImGui.getContentRegionAvailX())
        val layout = TrailingButtons.layout(available, widths.map { ceil(it) }, ceil(labelWidth), st.itemSpacingX, em(TrailingButtons.MIN_FIELD_EMS))
        val sized = layout.copy(fieldWidth = floor(if (layout.wrapped) layout.fieldWidth else layout.fieldWidth.coerceAtMost(maxField)).coerceAtLeast(1f))
        ImGui.setNextItemWidth(sized.fieldWidth)
        return TrailingButtons.Row(widths, sized, ImGui.getCursorScreenPosX() + available)
    }

    fun labeled(key: String): String {
        val text = strings.getString(key)
        val labelWidth = ceil(ImGui.calcTextSize(text, true).x + ImGui.getStyle().itemInnerSpacingX)
        val avail = floor(ImGui.getContentRegionAvailX())
        return if (avail - labelWidth >= em(TrailingButtons.MIN_FIELD_EMS)) {
            ImGui.setNextItemWidth(avail - labelWidth)
            "$text###$key"
        } else {
            textWrapped(text)
            ImGui.setNextItemWidth(avail.coerceAtLeast(1f))
            "###$key"
        }
    }

    fun labeledWithButtons(key: String, widths: List<Float>): Pair<TrailingButtons.Row, String> {
        val text = strings.getString(key)
        val st = ImGui.getStyle()
        val labelWidth = ImGui.calcTextSize(text, true).x + st.itemInnerSpacingX
        val buttons = widths.sumOf { (it + st.itemSpacingX).toDouble() }.toFloat()
        return if (ImGui.getContentRegionAvailX() - labelWidth - buttons >= em(TrailingButtons.MIN_FIELD_EMS)) {
            trailing(widths, text) to "$text###$key"
        } else {
            textWrapped(text)
            trailing(widths) to "###$key"
        }
    }

    fun labeledCheckbox(key: String, value: Boolean): Boolean = dataCheckbox(key, strings.getString(key), value, "$key.tooltip")

    fun dataCheckbox(id: String, text: String, value: Boolean, tooltipKey: String): Boolean {
        val clicked = ImGui.checkbox("###$id", value)
        Tooltips.text(strings.getString(tooltipKey))
        ImGui.sameLine(0f, ImGui.getStyle().itemInnerSpacingX)
        textWrapped(text)
        Tooltips.text(strings.getString(tooltipKey))
        if (ImGui.isItemClicked()) return true
        return clicked
    }

    fun section(title: String) {
        val needed = ImGui.calcTextSize(title).x + ImGui.getStyle().separatorTextPaddingX * 2f + em(1f)
        if (needed <= ImGui.getContentRegionAvailX()) MImGui.labeledSeparator(title)
        else { textWrapped(title); ImGui.separator() }
    }

    inline fun wrapped(block: () -> Unit) {
        ImGui.pushTextWrapPos(ImGui.getWindowContentRegionMaxX() - 1f)
        block()
        ImGui.popTextWrapPos()
    }

    fun textWrapped(text: String) = wrapped { ImGui.textUnformatted(text) }

    fun wrappedSelectable(id: String, text: String, selected: Boolean): Boolean {
        val width = floor(ImGui.getContentRegionAvailX()).coerceAtLeast(1f)
        val x = ImGui.getCursorPosX()
        val y = ImGui.getCursorPosY()
        val height = ImGui.calcTextSize(text, false, width - 1f).y
        val clicked = ImGui.selectable(id, selected, ImGuiSelectableFlags.AllowOverlap, width, height)
        val after = ImGui.getCursorPosY()
        ImGui.setCursorPos(x, y)
        ImGui.pushTextWrapPos(x + width - 1f)
        ImGui.textUnformatted(text)
        ImGui.popTextWrapPos()
        ImGui.setCursorPosY(maxOf(after, ImGui.getCursorPosY()))
        return clicked
    }

    fun buttonRow(vararg buttons: Pair<String, () -> Unit>) {
        buttons.forEachIndexed { i, (key, action) ->
            val label = fit(strings.getString(key))
            if (i > 0) flow(buttonWidth(label))
            if (strings.tipped(ImGui.button(label), key)) action()
        }
    }

    fun button(key: String, icon: String? = null): Boolean {
        val text = listOfNotNull(icon, strings.getString(key)).joinToString(" ")
        return strings.tipped(ImGui.button("${fit(text)}###$key"), key)
    }

    fun flowButton(key: String): Boolean {
        flow(buttonWidth(fit(strings.getString(key))))
        return button(key)
    }

    fun fieldWithButton(key: String, buttonKey: String, field: (String) -> Unit): Boolean {
        val (row, label) = labeledWithButtons(key, listOf(buttonWidth(strings.getString(buttonKey))))
        field(label)
        Tooltips.text(strings.getString("$key.tooltip"))
        row.next()
        return button(buttonKey)
    }

    fun frameField(key: String, value: ImInt): Boolean {
        ImGui.inputInt(labeled(key), value)
        Tooltips.text(strings.getString("$key.tooltip"))
        return ImGui.isItemDeactivatedAfterEdit()
    }

    fun labelAbove(key: String, field: (String) -> Unit): Boolean {
        textWrapped(strings.getString(key))
        ImGui.setNextItemWidth(-1f)
        field("###$key")
        Tooltips.text(strings.getString("$key.tooltip"))
        return ImGui.isItemDeactivatedAfterEdit()
    }

    fun iconButton(icon: String): Boolean {
        val size = WindowHeader.buttonSize()
        return ImGui.button(icon, size.width, size.height)
    }

    fun iconButtonWidth() = WindowHeader.buttonSize().width

    fun iconLabelButton(label: String): Boolean {
        val text = fit(label)
        val height = maxOf(WindowHeader.buttonSize().height, ImGui.calcTextSize(text, true).y + ImGui.getStyle().framePaddingY * 2f)
        return ImGui.button(text, 0f, height)
    }

    fun fullWidth() = ImGui.getWindowContentRegionMaxX() - ImGui.getWindowContentRegionMinX()

    fun fit(label: String): String =
        AnimatorLayout.wrapWords(label, fullWidth() - ImGui.getStyle().framePaddingX * 2f) { ImGui.calcTextSize(it, true).x }

    fun textCommit(key: String, label: String, current: String): String? {
        val buf = texts.getOrPut(key) { textBuffer(current) }
        if (activeEdit != key && buf.get() != current) buf.set(current)
        ImGui.inputText(label, buf)
        if (ImGui.isItemActivated()) activeEdit = key
        val done = ImGui.isItemDeactivatedAfterEdit()
        if (ImGui.isItemDeactivated() && activeEdit == key) activeEdit = null
        return if (done && buf.get() != current) buf.get() else null
    }

    fun floatCommit(key: String, label: String, current: Float, speed: Float, min: Float, max: Float, format: String): Float? {
        val buf = numbers.getOrPut(key) { floatArrayOf(current) }
        if (activeEdit != key) buf[0] = current
        NumberFields.dragFloat(label, buf, speed, min, max, format)
        if (ImGui.isItemActivated()) activeEdit = key
        val done = ImGui.isItemDeactivatedAfterEdit()
        if (ImGui.isItemDeactivated() && activeEdit == key) activeEdit = null
        return if (done && buf[0] != current) buf[0] else null
    }
}
