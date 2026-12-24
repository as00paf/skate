package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.automation.uiNumber
import com.pafoid.skate.editor.imgui.components.FieldRange
import com.pafoid.skate.editor.imgui.components.PlayChangeMarkers
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.theme.ThemeColors
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.flag.ImGuiCol
import imgui.type.ImInt
import org.joml.Vector2f
import org.joml.Vector3f
import org.joml.Vector4f
import java.io.File
import kotlin.math.max

object MImGui {
    var strings: StringManager? = null

    private fun tr(key: String, fallback: String): String = strings?.getString(key) ?: fallback

    /** Kept for callers outside the inspectors; rows now size their label column with [InspectorLayout]. */
    const val SENSIBILITY_SCALE = 0.005f
    const val SENSIBILITY_ROTATION = 0.1f
    private const val SENSIBILITY = 0.01f

    /**
     * A labelled value row: label and [control] side by side, the label column sized by [InspectorLayout] from the
     * width the row has, or stacked (label above, [control] full width) when the window is too narrow.
     */
    fun row(label: String, id: String = label, labelExtra: () -> Unit = {}, key: String? = null, control: () -> Unit) =
        drawRow(RowHead(label, id, key, labelExtra), null, control)

    /** A row's label side: its text, ImGui [id], UI-script [key] and what follows the label ([labelExtra]). */
    private class RowHead(val label: String, val id: String, val key: String?, val labelExtra: () -> Unit = {})

    /** [row]; a [controlWidth] (the pixels the control needs on one line) narrows the label column before it stacks. */
    private fun drawRow(head: RowHead, controlWidth: Float?, control: () -> Unit) {
        val label = head.label
        val id = head.id
        val key = head.key
        ImGui.pushID(id)
        UiProbe.row(key, label)
        val startX = ImGui.getCursorPosX()
        val available = ImGui.getContentRegionAvailX()
        val fontSize = ImGui.getFontSize().toFloat()
        val layout = if (controlWidth == null) {
            InspectorLayout.row(available, fontSize)
        } else {
            InspectorLayout.row(available, fontSize, controlWidth)
        }
        val changedInPlay = PlayChangeMarkers.isMarked(key ?: id)
        if (changedInPlay) ThemeColors.accent.let { ImGui.pushStyleColor(ImGuiCol.Text, it.x, it.y, it.z, it.w) }
        if (layout.stacked) {
            ImGui.pushTextWrapPos(0f)
            ImGui.textUnformatted(label)
            ImGui.popTextWrapPos()
            if (changedInPlay) playChangeMarker(label)
            head.labelExtra()
        } else {
            ImGui.alignTextToFramePadding()
            val shown = InspectorLayout.fit(label, layout.labelWidth - ImGui.getStyle().itemSpacingX) { ImGui.calcTextSize(it).x }
            ImGui.textUnformatted(shown)
            if (changedInPlay) playChangeMarker(label) else if (shown != label) Tooltips.always(label)
            head.labelExtra()
            ImGui.sameLine(startX + layout.labelWidth)
        }
        ImGui.pushItemWidth(-1f)
        control()
        UiProbe.rowControl()
        ImGui.popItemWidth()
        report(id)
        ImGui.popID()
    }

    private fun playChangeMarker(label: String) {
        ImGui.popStyleColor()
        Tooltips.always(label + "\n" + tr("play_changes.marker.tooltip", ""))
    }

    /**
     * `sameLine` when an item [width] pixels wide still fits on the current line, else nothing (the item goes on the
     * next line).
     */
    fun sameLineIfFits(width: Float) {
        val spacing = ImGui.getStyle().itemSpacingX
        val right = ImGui.getWindowPosX() + ImGui.getWindowContentRegionMaxX()
        if (ImGui.getItemRectMaxX() + spacing + width <= right) ImGui.sameLine()
    }

    /**
     * A button no wider than the space left on its line: a label too long for a narrow window is cut inside the button
     * instead of pushing it past the edge.
     */
    fun fitButton(label: String): Boolean {
        val avail = ImGui.getContentRegionAvailX()
        return if (buttonWidth(label) > avail) ImGui.button(label, avail.coerceAtLeast(ImGui.getFrameHeight()), 0f) else ImGui.button(label)
    }

    /**
     * A framed tree node whose [label] never widens the window: ImGui sizes a tree node by its label, so a long one
     * made a narrow inspector wider than itself.
     */
    fun treeHeader(label: String, id: String, flags: Int = 0): Boolean {
        val open = ImGui.treeNodeEx("##$id", flags or imgui.flag.ImGuiTreeNodeFlags.Framed)
        UiProbe.item(id, label, value = if (open) "open" else "closed")
        val style = ImGui.getStyle()
        val textX = ImGui.getItemRectMinX() + ImGui.getFontSize() + style.framePaddingX * 2f
        val right = ImGui.getItemRectMaxX() - style.framePaddingX
        val shown = InspectorLayout.fit(label, right - textX) { ImGui.calcTextSize(it).x }
        ImGui.getWindowDrawList().addText(textX, ImGui.getItemRectMinY() + style.framePaddingY, ImGui.getColorU32(ImGuiCol.Text), shown)
        if (shown != label) Tooltips.always(label)
        return open
    }

    fun buttonWidth(label: String): Float = ImGui.calcTextSize(label, true).x + ImGui.getStyle().framePaddingX * 2f

    fun wrappedText(text: String) {
        ImGui.pushTextWrapPos(0f)
        ImGui.textUnformatted(text)
        ImGui.popTextWrapPos()
    }

    private fun report(id: String) {
        val probe = InspectorLayout.probe ?: return
        val clip = ImGui.getWindowDrawList()
        probe(InspectorLayout.Field(id, ImGui.getItemRectMinX(), ImGui.getItemRectMaxX(), clip.clipRectMinX,
            ImGui.getWindowPosX() + ImGui.getWindowContentRegionMaxX(), ImGui.getItemRectMinY()))
    }

    private fun axisButtonWidth(): Float = ImGui.getFontSize() * InspectorLayout.AXIS_BUTTON_EMS

    /** The narrowest number field that still shows a value such as `-22.000` whole. */
    private fun axisMinField(): Float = max(
        ImGui.getFontSize() * InspectorLayout.MIN_FIELD_EMS,
        ImGui.calcTextSize(AXIS_SAMPLE).x + ImGui.getStyle().itemInnerSpacingX * 2f,
    )

    private const val AXIS_SAMPLE = "-00.000"

    /** The width [count] axes need on one line ([InspectorLayout.axesWidth]), for [row]'s `controlWidth`. */
    private fun axesWidth(count: Int): Float =
        InspectorLayout.axesWidth(count, axisButtonWidth(), ImGui.getStyle().itemInnerSpacingX, axisMinField())

    /**
     * [count] axis fields (X, Y, Z, W): a coloured reset button and a number field each, on one line when they fit,
     * else one per line ([InspectorLayout.axes]).
     */
    private fun axisFields(count: Int, get: (Int) -> Float, set: (Int, Float) -> Unit, reset: (Int) -> Unit, sens: Float): Boolean {
        val height = ImGui.getFrameHeight()
        val button = axisButtonWidth()
        val spacing = ImGui.getStyle().itemInnerSpacingX
        val layout = InspectorLayout.axes(ImGui.getContentRegionAvailX(), count, button, spacing, axisMinField())
        var changed = false
        for (i in 0 until count) {
            if (i > 0 && layout.oneLine) ImGui.sameLine(0f, spacing)
            pushAxisColors(i)
            if (ImGui.button(AXES[i], button, height)) {
                reset(i)
                changed = true
            }
            ImGui.popStyleColor(3)
            ImGui.sameLine(0f, 0f)
            ImGui.setNextItemWidth(layout.fieldWidth)
            val v = floatArrayOf(get(i))
            if (ImGui.dragFloat("##${AXES[i]}", v, sens)) {
                set(i, v[0])
                changed = true
            }
            NumberFieldFeedback.afterField()
            if (UiProbe.active) UiProbe.item(AXES[i], value = uiNumber(v[0]), inRow = true)
            report("axis_${AXES[i]}")
        }
        return changed
    }

    private val AXES = arrayOf("X", "Y", "Z", "W")

    fun drawVec2Control(
        label: String,
        values: Vector2f,
        resetValue: Float = 0f,
        sens: Float = SENSIBILITY,
        key: String? = null,
    ) {
        drawRow(RowHead(label, label, key), axesWidth(2)) {
            axisFields(2, { values[it] }, { i, v -> values.setComponent(i, v) }, { values.setComponent(it, resetValue) }, sens)
        }
    }

    fun drawVec3Control(
        label: String,
        values: Vector3f,
        resetValue: Float = 0f,
        sens: Float = SENSIBILITY,
        key: String? = null,
    ) {
        drawRow(RowHead(label, label, key), axesWidth(3)) {
            axisFields(3, { values[it] }, { i, v -> values.setComponent(i, v) }, { values.setComponent(it, resetValue) }, sens)
        }
    }

    private var uniformScaling: Boolean = true

    /**
     * A Transform vector row; [key] (`translation`) names it for UI scripts and picks its label
     * `component.Transform.<key>`.
     */
    fun drawVec3TransformControl(
        key: String,
        values: Vector3f,
        resetValue: Float = 0f,
        sens: Float = SENSIBILITY,
        scale: Boolean = false,
    ) {
        val label = tr("component.Transform.$key", key)
        val uniform = { uniformScaling && scale }
        val head = RowHead(label, label, key) {
            if (scale) {
                // A small link toggle that fits the label column; its name is the tooltip.
                ImGui.sameLine()
                val icon = if (uniformScaling) Icons.LINK else Icons.UNLOCK
                if (ImGui.smallButton("$icon###uniform_scaling")) uniformScaling = !uniformScaling
                Tooltips.text(tr("lbl.transform.uniform", "Uniform"))
            }
        }
        drawRow(head, axesWidth(3)) {
            axisFields(
                3,
                get = { values[it] },
                set = { i, v ->
                    if (uniform()) {
                        val diff = v - values[i]
                        for (a in 0..2) values.setComponent(a, if (a == i) v else values[a] + diff)
                    } else {
                        values.setComponent(i, v)
                    }
                },
                reset = { i -> if (uniform()) values.set(resetValue) else values.setComponent(i, resetValue) },
                sens = sens,
            )
        }
    }

    fun sliderFloat(value: Float, label: String, min: Float = 0f, max: Float = 1f): Float {
        val valueArr = floatArrayOf(value)
        row(label) { ImGui.sliderFloat("##slider_float", valueArr, min, max) }
        return valueArr[0]
    }

    fun checkbox(label: String, value: Boolean, id: String = label, key: String? = null): Boolean {
        var clicked = false
        row(label, id, key = key) {
            clicked = ImGui.checkbox("##value", value)
            if (UiProbe.active) UiProbe.rowValue((value != clicked).toString())
        }
        return clicked
    }

    /** A checkbox whose label takes the row's full width, for long labels that a label column would cut. */
    fun checkboxWide(label: String, value: Boolean, id: String = label, key: String? = null): Boolean {
        ImGui.pushID(id)
        UiProbe.row(key, label)
        val clicked = ImGui.checkbox("$label##value", value)
        if (UiProbe.active) UiProbe.rowValue((value != clicked).toString())
        UiProbe.rowControl()
        report(id)
        ImGui.popID()
        return clicked
    }

    fun <T> field(label: String, id: String = label, control: () -> T): T {
        var result: T? = null
        row(label, id) { result = control() }
        @Suppress("UNCHECKED_CAST")
        return result as T
    }

    fun dragFloat(label: String, value: Float, range: FieldRange = FieldRange.NONE, key: String? = null): Float {
        val valArray = floatArrayOf(value)
        row(label, key = key) {
            dragFloatRanged("##dragFloat", valArray, 0.1f, range)
            if (UiProbe.active) UiProbe.rowValue(uiNumber(valArray[0]))
        }
        return valArray[0]
    }

    fun dragFloatRanged(id: String, values: FloatArray, defaultSpeed: Float, range: FieldRange): Boolean {
        val changed = if (!range.bounded) {
            ImGui.dragFloat(id, values, range.floatSpeed(defaultSpeed))
        } else {
            val speed = range.floatSpeed(defaultSpeed)
            ImGui.dragFloat(id, values, speed, range.clamp(-Float.MAX_VALUE), range.clamp(Float.MAX_VALUE))
        }
        NumberFieldFeedback.afterField()
        return changed
    }

    fun dragIntRanged(id: String, values: IntArray, defaultSpeed: Float, range: FieldRange): Boolean {
        if (!range.bounded) return ImGui.dragInt(id, values, range.floatSpeed(defaultSpeed))
        return ImGui.dragInt(id, values, range.floatSpeed(defaultSpeed), range.clamp(Int.MIN_VALUE), range.clamp(Int.MAX_VALUE))
    }

    fun dragInt(label: String, value: Int, range: FieldRange = FieldRange.NONE, key: String? = null): Int {
        val valArray = intArrayOf(value)
        row(label, key = key) {
            dragIntRanged("##dragInt", valArray, 1f, range)
            if (UiProbe.active) UiProbe.rowValue(valArray[0].toString())
        }
        return valArray[0]
    }

    @Suppress("UNCHECKED_CAST")
    fun <T : Enum<*>> enumDropdown(label: String, value: T): T {
        val index = ImInt(value.ordinal)
        val constants = value.declaringJavaClass.enumConstants
        val names = strings?.let { s -> constants.map { EnumLabels.of(s, it as Enum<*>) } } ?: constants.map { it.toString() }
        row(label) { ImGui.combo("##$label", index, names.toTypedArray(), names.size) }
        return constants[index.get()] as T
    }

    fun textureDropdown(label: String, value: Texture?, assetsManager: AssetsManager, defaultValue: String): Texture? {
        val values = assetsManager.getTextures()
        val labels = values.map { texture ->
            texture.filePath?.let { File(it).nameWithoutExtension } ?: tr("lbl.texture.embedded", "Embedded Texture")
        }.toMutableList()
        if (value == null) labels.add(0, defaultValue)
        val index = ImInt(max(0, values.indexOf(value)))

        var removed = false
        var result = false
        row(label) {
            // The combo leaves room for Delete at the current style (it was cut off at the right end).
            val remove = "${Icons.TRASH}##remove"
            val trailing = TrailingButtons.begin(remove)
            result = ImGui.combo("##$label", index, labels.toTypedArray(), labels.size)
            trailing.next()
            removed = ImGui.button(remove)
            strings?.let { Tooltips.show(it, "lbl.texture.remove.tooltip") }
        }
        return when {
            removed -> null
            result -> if (value == null) values.getOrNull(index.get() - 1) else values.getOrNull(index.get())
            else -> value
        }
    }

    fun colorPicker4(label: String, color: Vector4f): Boolean {
        var res = false
        row(label) {
            val imColor = floatArrayOf(color.x, color.y, color.z, color.w)
            if (ImGui.colorEdit4("##colorPicker", imColor)) {
                color.set(imColor[0], imColor[1], imColor[2], imColor[3])
                res = true
            }
        }
        return res
    }

    fun colorPicker3(label: String, color: Vector3f): Boolean {
        var res = false
        row(label) {
            val imColor = floatArrayOf(color.x, color.y, color.z)
            if (ImGui.colorEdit3("##colorPicker3", imColor)) {
                color.set(imColor[0], imColor[1], imColor[2])
                res = true
            }
        }
        return res
    }

    fun coloredText(text: String, r: Float, g: Float, b: Float, a: Float = 1f) {
        ImGui.pushStyleColor(ImGuiCol.Text, r, g, b, a)
        ImGui.textUnformatted(text)
        ImGui.popStyleColor()
    }

    fun warningText(text: String) {
        coloredText(text, 1f, 0.8f, 0f)
    }

    fun errorText(text: String) {
        coloredText(text, 1f, 0.3f, 0.3f)
    }

    fun successText(text: String) {
        coloredText(text, 0.3f, 0.9f, 0.3f)
    }

    fun textDisabled(text: String) {
        coloredText(text, 0.5f, 0.5f, 0.5f)
    }

    fun iconButton(
        icon: String,
        size: Float = 30f,
        tooltip: String? = null,
        active: Boolean = false,
        disabled: Boolean = false
    ): Boolean {
        if (disabled) {
            ImGui.pushStyleColor(ImGuiCol.Button, 0.3f, 0.3f, 0.3f, 0.5f)
            ImGui.pushStyleColor(ImGuiCol.ButtonHovered, 0.4f, 0.4f, 0.4f, 0.5f)
            ImGui.pushStyleColor(ImGuiCol.ButtonActive, 0.5f, 0.5f, 0.5f, 0.5f)
        } else if (active) {
            ImGui.pushStyleColor(ImGuiCol.Button, 0.2f, 0.6f, 0.2f, 1f)
        }

        val clicked = ImGui.button(icon, size, size)

        when {
            disabled -> ImGui.popStyleColor(3)
            active -> ImGui.popStyleColor(1)
        }

        if (tooltip != null) Tooltips.text(tooltip)

        return clicked && !disabled
    }

    fun labeledSeparator(label: String) {
        ImGui.separatorText(label)
    }

    fun separator(spacing: Float = 4f) {
        if (spacing > 0) ImGui.dummy(0f, spacing)
        ImGui.separator()
    }

    fun section(
        title: String,
        defaultOpen: Boolean = true,
        id: String = title,
        content: () -> Unit
    ) {
        val flags = imgui.flag.ImGuiTreeNodeFlags.FramePadding or
                    imgui.flag.ImGuiTreeNodeFlags.SpanAvailWidth

        if (defaultOpen) {
            if (ImGui.treeNodeEx(id, flags, title)) {
                content()
                ImGui.treePop()
            }
        } else {
            if (ImGui.treeNodeEx(id, flags or imgui.flag.ImGuiTreeNodeFlags.DefaultOpen, title)) {
                content()
                ImGui.treePop()
            }
        }
    }

    fun dragFloat3(label: String, values: FloatArray, speed: Float = 0.01f): Boolean {
        var changed = false
        row(label) { changed = ImGui.dragFloat3("##dragFloat3", values, speed) }
        return changed
    }

    fun colorEdit3(label: String, color: FloatArray): Boolean {
        var changed = false
        row(label) { changed = ImGui.colorEdit3("##colorEdit3", color) }
        return changed
    }

    private fun pushAxisColors(axis: Int) {
        when (axis) {
            0 -> {
                ImGui.pushStyleColor(ImGuiCol.Button, 0.8f, 0.1f, 0.15f, 1f)
                ImGui.pushStyleColor(ImGuiCol.ButtonHovered, 0.9f, 0.2f, 0.2f, 1f)
                ImGui.pushStyleColor(ImGuiCol.ButtonActive, 0.8f, 0.1f, 0.15f, 1f)
            }
            1 -> {
                ImGui.pushStyleColor(ImGuiCol.Button, 0.2f, 0.7f, 0.2f, 1f)
                ImGui.pushStyleColor(ImGuiCol.ButtonHovered, 0.3f, 0.8f, 0.3f, 1f)
                ImGui.pushStyleColor(ImGuiCol.ButtonActive, 0.2f, 0.7f, 0.2f, 1f)
            }
            2 -> {
                ImGui.pushStyleColor(ImGuiCol.Button, 0.1f, 0.25f, 0.8f, 1f)
                ImGui.pushStyleColor(ImGuiCol.ButtonHovered, 0.2f, 0.35f, 0.9f, 1f)
                ImGui.pushStyleColor(ImGuiCol.ButtonActive, 0.1f, 0.25f, 0.8f, 1f)
            }
        }
    }

    fun propertyRow(
        label: String,
        helpTooltip: String? = null,
        onReset: (() -> Unit)? = null,
        key: String? = null,
        widget: () -> Unit,
    ) = labelledRow(label, { helpTooltip?.let(Tooltips::always) }, onReset, key, widget)

    /** [propertyRow] with a visible (?) marker after the label when [helpTooltip] is set. */
    fun helpedRow(
        label: String,
        helpTooltip: String? = null,
        onReset: (() -> Unit)? = null,
        key: String? = null,
        widget: () -> Unit,
    ) = labelledRow(label, { helpTooltip?.let(::helpMarker) }, onReset, key, widget)

    private fun labelledRow(label: String, labelExtra: () -> Unit, onReset: (() -> Unit)?, key: String?, widget: () -> Unit) {
        val resetLabel = "${Icons.ARROW_ROTATE}##reset_$label"
        row(label, labelExtra = labelExtra, key = key) {
            // A reset button gets its room first; the widget takes the rest instead of pushing it out.
            val trailing = onReset?.let { TrailingButtons.begin(resetLabel) }
            trailing?.let { ImGui.pushItemWidth(it.layout.fieldWidth) }
            widget()
            UiProbe.rowControl() // The widget, not the reset button after it.
            trailing?.let { ImGui.popItemWidth() }
            if (onReset != null) {
                trailing?.next()
                if (ImGui.button(resetLabel)) onReset()
            }
        }
    }

    fun helpMarker(text: String) {
        ImGui.sameLine()
        textDisabled("(?)")
        Tooltips.always(text)
    }

    /** A collapsing header that scripts find by [key], with its `open`/`closed` state. */
    fun collapsingHeader(key: String, label: String, flags: Int = 0): Boolean {
        val open = ImGui.collapsingHeader(label, flags)
        UiProbe.item(key, label, value = if (open) "open" else "closed")
        return open
    }

    /**
     * A combo whose closed box is reported under [key] with its [preview] as value (while open, ImGui's last item is
     * the list); build its entries with [comboItem] in [entries].
     */
    fun combo(key: String, label: String, preview: String, entries: () -> Unit) {
        if (ImGui.beginCombo(label, preview)) {
            entries()
            ImGui.endCombo()
        } else {
            UiProbe.item(key, label.substringBefore("##"), value = preview)
        }
    }

    /** A combo entry ([ImGui.selectable] between `beginCombo` and `endCombo`); scripts find it as `popup/<text>`. */
    fun comboItem(text: String, selected: Boolean): Boolean {
        val clicked = ImGui.selectable(text, selected)
        UiProbe.popupItem(text)
        return clicked
    }

    fun propertyRowReadOnly(label: String, value: String, helpTooltip: String? = null) {
        row(label, labelExtra = { if (helpTooltip != null) Tooltips.text(helpTooltip) }) {
            ImGui.pushTextWrapPos(0f)
            textDisabled(value)
            ImGui.popTextWrapPos()
        }
    }
}
