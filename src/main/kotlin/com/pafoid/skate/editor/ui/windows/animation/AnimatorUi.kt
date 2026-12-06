package com.pafoid.skate.editor.ui.windows.animation

import com.pafoid.skate.editor.animation.controllereditor.AnimatorLayout
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.TrailingButtons
import com.pafoid.skate.editor.imgui.WindowHeader
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.animation.graph.ConditionOp
import com.pafoid.skate.engine.animation.graph.ParameterType
import com.pafoid.skate.engine.animation.graph.TransitionDef
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.components.Animator
import imgui.ImGui
import imgui.flag.ImGuiSelectableFlags
import imgui.type.ImString
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Layout helpers of the Animator window panels (ANI-25: sized from the style, rows wrap instead of running off the
 * panel), its commit-on-release fields and the wording of parameter types, operators and transitions.
 */
class AnimatorUi(private val strings: StringManager) {

    /** In-progress text and number edits: committed on Enter / when the field loses focus. */
    private val texts = HashMap<String, ImString>()
    private val numbers = HashMap<String, FloatArray>()
    private var activeEdit: String? = null

    fun typeName(t: ParameterType) = strings.getString("lbl.animator_window.type.${t.name.lowercase()}")
    fun opName(op: ConditionOp) = strings.getString("lbl.animator_window.op.${op.name.lowercase()}")

    /** "walking → running when speed is greater than 2 (blend 0.20 s)" (ANI-21 §3.3). */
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

    /** The right edge of the current panel's content, in screen pixels. */
    fun rowRight() = ImGui.getWindowPosX() + ImGui.getWindowContentRegionMaxX()

    /**
     * Before an item [width] pixels wide that follows another one: on the same line when it fits, else on the next
     * (EDT-86's rule, [TrailingButtons.fitsOnLine]).
     */
    fun flow(width: Float) {
        if (TrailingButtons.fitsOnLine(ImGui.getItemRectMaxX(), width, ImGui.getStyle().itemSpacingX, rowRight())) ImGui.sameLine()
    }

    fun buttonWidth(label: String) = TrailingButtons.buttonWidth(ImGui.calcTextSize(label, true).x, ImGui.getStyle().framePaddingX)

    /**
     * EDT-86's [TrailingButtons] for buttons of known [widths] (our icon buttons are wider than their glyph): sets the
     * next field's width so they fit after it, or they wrap to the next line. [fieldLabel] is the field's visible label.
     */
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

    /**
     * The label to give the next field for the string [key]: beside the field when both fit, else on its own (wrapped)
     * line above and the field takes the whole width. The ID stays `###key` either way.
     */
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

    /** [labeled] with buttons of [widths] after the field: returns their row and the field's label. */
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

    /** A checkbox whose label (the string [key]) wraps next to the box; its tooltip is `[key].tooltip`. */
    fun labeledCheckbox(key: String, value: Boolean): Boolean = dataCheckbox(key, strings.getString(key), value, "$key.tooltip")

    /** A checkbox with the label [text] (data or translated) wrapping next to the box. */
    fun dataCheckbox(id: String, text: String, value: Boolean, tooltipKey: String): Boolean {
        val clicked = ImGui.checkbox("###$id", value)
        Tooltips.always(strings.getString(tooltipKey))
        ImGui.sameLine(0f, ImGui.getStyle().itemInnerSpacingX)
        textWrapped(text)
        Tooltips.always(strings.getString(tooltipKey))
        if (ImGui.isItemClicked()) return true
        return clicked
    }

    /** A section title: EDT's separator with text when it fits, else the wrapped text over a plain separator. */
    fun section(title: String) {
        val needed = ImGui.calcTextSize(title).x + ImGui.getStyle().separatorTextPaddingX * 2f + em(1f)
        if (needed <= ImGui.getContentRegionAvailX()) MImGui.labeledSeparator(title)
        else { textWrapped(title); ImGui.separator() }
    }

    /**
     * Text items in [block] (coloured or not) wrap at the panel's edge. One pixel short of it: ImGui rounds a text's
     * width up, so a line wrapped exactly at the edge can end a pixel past it.
     */
    inline fun wrapped(block: () -> Unit) {
        ImGui.pushTextWrapPos(ImGui.getWindowContentRegionMaxX() - 1f)
        block()
        ImGui.popTextWrapPos()
    }

    fun textWrapped(text: String) = wrapped { ImGui.textUnformatted(text) }

    /** A full-width selectable row showing [text] wrapped onto as many lines as it needs. */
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

    /** Translated buttons that wrap as a row; each is `strings.tipped` with its key. */
    fun buttonRow(vararg buttons: Pair<String, () -> Unit>) {
        buttons.forEachIndexed { i, (key, action) ->
            val label = fit(strings.getString(key))
            if (i > 0) flow(buttonWidth(label))
            if (strings.tipped(ImGui.button(label), key)) action()
        }
    }

    /**
     * An icon-only button sized like the header's `?` (EDT-67/76): at least square and tall enough for the icon glyph
     * at any font scale or frame padding. `smallButton` has no vertical padding and cut the icon off (ANI-24).
     */
    fun iconButton(icon: String): Boolean {
        val size = WindowHeader.buttonSize()
        return ImGui.button(icon, size.width, size.height)
    }

    fun iconButtonWidth() = WindowHeader.buttonSize().width

    /**
     * A text button (with an icon) at least as tall as [iconButton], so rows of mixed buttons line up and nothing is
     * cut; a label too wide for the panel goes on several lines ([fit]).
     */
    fun iconLabelButton(label: String): Boolean {
        val text = fit(label)
        val height = maxOf(WindowHeader.buttonSize().height, ImGui.calcTextSize(text, true).y + ImGui.getStyle().framePaddingY * 2f)
        return ImGui.button(text, 0f, height)
    }

    /** The panel's content width (a full line). */
    fun fullWidth() = ImGui.getWindowContentRegionMaxX() - ImGui.getWindowContentRegionMinX()

    /** [label] broken onto several lines when the button would be wider than the panel ([AnimatorLayout.wrapWords]). */
    fun fit(label: String): String =
        AnimatorLayout.wrapWords(label, fullWidth() - ImGui.getStyle().framePaddingX * 2f) { ImGui.calcTextSize(it, true).x }

    /** A text field showing [current] (its width set before); returns the new text once, when the edit is confirmed. */
    fun textCommit(key: String, label: String, current: String): String? {
        val buf = texts.getOrPut(key) { ImString(current, 256) }
        if (activeEdit != key && buf.get() != current) buf.set(current)
        ImGui.inputText(label, buf)
        if (ImGui.isItemActivated()) activeEdit = key
        val done = ImGui.isItemDeactivatedAfterEdit()
        if (ImGui.isItemDeactivated() && activeEdit == key) activeEdit = null
        return if (done && buf.get() != current) buf.get() else null
    }

    /** A drag field showing [current] (its width set before); returns the value once, on release or Enter. */
    fun floatCommit(key: String, label: String, current: Float, speed: Float, min: Float, max: Float, format: String): Float? {
        val buf = numbers.getOrPut(key) { floatArrayOf(current) }
        if (activeEdit != key) buf[0] = current
        ImGui.dragFloat(label, buf, speed, min, max, format)
        if (ImGui.isItemActivated()) activeEdit = key
        val done = ImGui.isItemDeactivatedAfterEdit()
        if (ImGui.isItemDeactivated() && activeEdit == key) activeEdit = null
        return if (done && buf[0] != current) buf[0] else null
    }
}
