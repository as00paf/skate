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

    const val SENSIBILITY_SCALE = 0.005f
    const val SENSIBILITY_ROTATION = 0.1f
    private const val SENSIBILITY = 0.01f

    fun row(label: String, id: String = label, labelExtra: () -> Unit = {}, key: String? = null, control: () -> Unit) =
        drawRow(RowHead(label, id, key, labelExtra = labelExtra), null, control)

    private class RowHead(
        val label: String,
        val id: String,
        val key: String?,
        val wholeLabel: Boolean = false,
        val labelExtra: () -> Unit = {},
    )

    private var sharedPrefix = 0

    internal fun nextLabelShares(length: Int) {
        sharedPrefix = length
    }

    private class LabelColumn(val known: Float) {
        var measured = 0f
    }

    private val labelWidths = HashMap<String, Float>()
    private var labelColumn: LabelColumn? = null

    fun wholeLabels(id: String, rows: () -> Unit) {
        val outer = labelColumn
        val column = LabelColumn(labelWidths[id] ?: 0f)
        labelColumn = column
        try {
            rows()
        } finally {
            labelColumn = outer
            labelWidths[id] = column.measured
        }
    }

    private fun measureLabel(column: LabelColumn, label: String, startX: Float, available: Float) {
        val spacing = ImGui.getStyle().itemSpacingX
        val drawn = maxOf(ImGui.calcTextSize(label).x, ImGui.getItemRectMaxX() - startX) + spacing
        if (drawn <= InspectorLayout.widestLabel(available, ImGui.getFontSize().toFloat())) {
            column.measured = max(column.measured, drawn)
        }
    }

    private fun rowLayout(label: String, available: Float, controlWidth: Float?): InspectorLayout.Row {
        val fontSize = ImGui.getFontSize().toFloat()
        val column = labelColumn
        return when {
            controlWidth != null -> InspectorLayout.row(available, fontSize, controlWidth)
            column != null -> {
                val own = ImGui.calcTextSize(label).x + ImGui.getStyle().itemSpacingX
                InspectorLayout.wholeLabels(available, fontSize, max(column.known, own))
            }
            else -> InspectorLayout.row(available, fontSize)
        }
    }

    private fun stacks(head: RowHead, layout: InspectorLayout.Row, shown: String): Boolean {
        val ambiguous = InspectorLayout.isAmbiguous(head.label, shown, sharedPrefix)
        sharedPrefix = 0
        val keepWhole = head.wholeLabel || labelColumn != null
        return layout.stacked || ambiguous || (keepWhole && shown != head.label)
    }

    private fun drawRow(head: RowHead, controlWidth: Float?, control: () -> Unit) {
        val label = head.label
        val id = head.id
        val key = head.key
        ImGui.pushID(id)
        UiProbe.row(key, label)
        val startX = ImGui.getCursorPosX()
        val available = ImGui.getContentRegionAvailX()
        val column = labelColumn
        val startScreenX = ImGui.getCursorScreenPosX()
        val spacing = ImGui.getStyle().itemSpacingX
        val layout = rowLayout(label, available, controlWidth)
        val labelRoom = layout.labelWidth - spacing
        val shown = if (layout.stacked) label else InspectorLayout.fit(label, labelRoom) { ImGui.calcTextSize(it).x }
        val stacked = stacks(head, layout, shown)
        val changedInPlay = PlayChangeMarkers.isMarked(key ?: id)
        if (changedInPlay) ThemeColors.accent.let { ImGui.pushStyleColor(ImGuiCol.Text, it.x, it.y, it.z, it.w) }
        if (stacked) {
            ImGui.pushTextWrapPos(0f)
            ImGui.textUnformatted(label)
            ImGui.popTextWrapPos()
            if (changedInPlay) playChangeMarker(label)
            head.labelExtra()
            column?.let { measureLabel(it, label, startScreenX, available) }
        } else {
            ImGui.alignTextToFramePadding()
            ImGui.textUnformatted(shown)
            if (changedInPlay) playChangeMarker(label) else if (shown != label) Tooltips.always(label)
            head.labelExtra()
            column?.let { measureLabel(it, label, startScreenX, available) }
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

    fun sameLineIfFits(width: Float) {
        val spacing = ImGui.getStyle().itemSpacingX
        val right = ImGui.getWindowPosX() + ImGui.getWindowContentRegionMaxX()
        if (ImGui.getItemRectMaxX() + spacing + width <= right) ImGui.sameLine()
    }

    fun fitButton(label: String): Boolean {
        val avail = ImGui.getContentRegionAvailX()
        return if (buttonWidth(label) > avail) ImGui.button(label, avail.coerceAtLeast(ImGui.getFrameHeight()), 0f) else ImGui.button(label)
    }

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

    fun comboWidth(minimum: Float, texts: List<String>): Float {
        val widest = texts.maxOfOrNull { ImGui.calcTextSize(it).x } ?: 0f
        return max(minimum, widest + ImGui.getStyle().framePaddingX * 2f + ImGui.getFrameHeight())
    }

    fun fieldWidth(minimum: Float, text: String): Float = max(minimum, buttonWidth(text))

    fun wrapped(content: () -> Unit) {
        ImGui.pushTextWrapPos(0f)
        content()
        ImGui.popTextWrapPos()
    }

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

    private fun axisMinField(): Float = max(
        ImGui.getFontSize() * InspectorLayout.MIN_FIELD_EMS,
        ImGui.calcTextSize(AXIS_SAMPLE).x + ImGui.getStyle().itemInnerSpacingX * 2f,
    )

    private const val AXIS_SAMPLE = "-00.000"

    private fun axesWidth(count: Int): Float =
        InspectorLayout.axesWidth(count, axisButtonWidth(), ImGui.getStyle().itemInnerSpacingX, axisMinField())

    @Suppress("LongParameterList")
    private class AxisFields(
        val get: (Int) -> Float,
        val set: (Int, Float) -> Unit,
        val reset: (Int) -> Unit,
        val sens: Float,
        val range: FieldRange = FieldRange.NONE,
        val started: () -> Unit = {},
        val usable: (Int, Float) -> Boolean = { _, _ -> true },
    )

    private fun axisFields(count: Int, axes: AxisFields): Boolean {
        val height = ImGui.getFrameHeight()
        val button = axisButtonWidth()
        val spacing = ImGui.getStyle().itemInnerSpacingX
        val layout = InspectorLayout.axes(ImGui.getContentRegionAvailX(), count, button, spacing, axisMinField())
        var changed = false
        for (i in 0 until count) {
            if (i > 0 && layout.oneLine) ImGui.sameLine(0f, spacing)
            pushAxisColors(i)
            if (ImGui.button(AXES[i], button, height)) {
                axes.reset(i)
                changed = true
            }
            ImGui.popStyleColor(3)
            ImGui.sameLine(0f, 0f)
            ImGui.setNextItemWidth(layout.fieldWidth)
            val v = floatArrayOf(axes.get(i))
            val edited = dragFloatRanged("##${AXES[i]}", v, axes.sens, axes.range) { axes.usable(i, it) }
            if (ImGui.isItemActivated()) axes.started()
            if (edited) {
                axes.set(i, v[0])
                changed = true
            }
            if (UiProbe.active) UiProbe.item(AXES[i], value = uiNumber(v[0]), inRow = true)
            report("axis_${AXES[i]}")
        }
        return changed
    }

    private val AXES = arrayOf("X", "Y", "Z", "W")

    @Suppress("LongParameterList")
    fun drawVec2Control(
        label: String,
        values: Vector2f,
        resetValue: Float = 0f,
        sens: Float = SENSIBILITY,
        key: String? = null,
        range: FieldRange = FieldRange.NONE,
    ) {
        drawRow(RowHead(label, label, key), axesWidth(2)) {
            val reset = range.clamp(resetValue)
            axisFields(
                2,
                AxisFields(
                    get = { values[it] },
                    set = { i, v -> values.setComponent(i, v) },
                    reset = { values.setComponent(it, reset) },
                    sens = sens,
                    range = range,
                ),
            )
        }
    }

    @Suppress("LongParameterList")
    fun drawVec3Control(
        label: String,
        values: Vector3f,
        resetValue: Float = 0f,
        sens: Float = SENSIBILITY,
        key: String? = null,
        range: FieldRange = FieldRange.NONE,
        wholeLabel: Boolean = false,
    ) {
        drawRow(RowHead(label, label, key, wholeLabel), axesWidth(3)) {
            val reset = range.clamp(resetValue)
            axisFields(
                3,
                AxisFields(
                    get = { values[it] },
                    set = { i, v -> values.setComponent(i, v) },
                    reset = { values.setComponent(it, reset) },
                    sens = sens,
                    range = range,
                ),
            )
        }
    }

    private var uniformScaling: Boolean = true

    private val linkedStart = Vector3f()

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
                ImGui.sameLine()
                val icon = if (uniformScaling) Icons.LINK else Icons.UNLOCK
                if (ImGui.smallButton("$icon###uniform_scaling")) uniformScaling = !uniformScaling
                Tooltips.text(tr("lbl.transform.uniform", "Uniform"))
            }
        }
        drawRow(head, axesWidth(3)) {
            axisFields(
                3,
                AxisFields(
                    get = { values[it] },
                    set = { i, v ->
                        if (uniform()) values.set(linkedScale(linkedStart, i, v)) else values.setComponent(i, v)
                    },
                    reset = { i -> if (uniform()) values.set(resetValue) else values.setComponent(i, resetValue) },
                    sens = sens,
                    started = { linkedStart.set(values) },
                    usable = { i, v -> !uniform() || linkedScale(linkedStart, i, v).isFinite },
                ),
            )
        }
    }

    fun sliderFloat(value: Float, label: String, min: Float = 0f, max: Float = 1f): Float {
        val valueArr = floatArrayOf(value)
        row(label) {
            NumberFields.floats("##slider_float", valueArr, FieldRange.NONE) {
                ImGui.sliderFloat("##slider_float", valueArr, min, max)
            }
        }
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

    fun dragFloatRanged(
        id: String,
        values: FloatArray,
        defaultSpeed: Float,
        range: FieldRange,
        usable: (Float) -> Boolean = { true },
    ): Boolean = NumberFields.floats(id, values, range, usable) {
        val speed = range.floatSpeed(defaultSpeed)
        if (range.bounded) {
            ImGui.dragFloat(id, values, speed, range.clamp(-Float.MAX_VALUE), range.clamp(Float.MAX_VALUE))
        } else {
            ImGui.dragFloat(id, values, speed)
        }
    }

    fun dragIntRanged(id: String, values: IntArray, defaultSpeed: Float, range: FieldRange): Boolean =
        NumberFields.ints(id, values, range) {
            val speed = range.floatSpeed(defaultSpeed)
            if (range.bounded) {
                ImGui.dragInt(id, values, speed, range.clamp(Int.MIN_VALUE), range.clamp(Int.MAX_VALUE))
            } else {
                ImGui.dragInt(id, values, speed)
            }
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
        row(label) { changed = NumberFields.dragFloat3("##dragFloat3", values, speed) }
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
            val trailing = onReset?.let { TrailingButtons.begin(resetLabel) }
            trailing?.let { ImGui.pushItemWidth(it.layout.fieldWidth) }
            widget()
            UiProbe.rowControl()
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

    fun collapsingHeader(key: String, label: String, flags: Int = 0): Boolean {
        val open = ImGui.collapsingHeader(label, flags)
        UiProbe.item(key, label, value = if (open) "open" else "closed")
        return open
    }

    fun combo(key: String, label: String, preview: String, flags: Int = 0, entries: () -> Unit) {
        if (ImGui.beginCombo(label, preview, flags)) {
            entries()
            ImGui.endCombo()
        } else {
            UiProbe.item(key, label.substringBefore("##"), value = preview)
        }
    }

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
