package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.ui.NineSliceInsets
import com.pafoid.skate.engine.render.ui.UiDrawList
import com.pafoid.skate.engine.render.ui.UiFont
import com.pafoid.skate.engine.render.ui.forEachTextLine
import com.pafoid.skate.engine.render.ui.wrapTextLines
import org.joml.Vector4f
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val FOCUS_DEFAULT_COLOR = Vector4f(1f, 0.8f, 0.2f, 1f)
private const val PREVIOUS_ARROW = "<"
private const val NEXT_ARROW = ">"
private const val DISABLED_SLIDER_ALPHA = 0.4f

/** Corners (x, y pairs) around the centre, as parts of the element's size; y goes down. */
private val FULL_RECT = floatArrayOf(-0.5f, -0.5f, 0.5f, -0.5f, 0.5f, 0.5f, -0.5f, 0.5f)

/** Tip, right end, notch, left end. */
private val ARROWHEAD = floatArrayOf(0f, -0.5f, 0.4f, 0.5f, 0f, 0.25f, -0.4f, 0.5f)
private val KEYBOARD_PANEL_COLOR = Vector4f(0.05f, 0.05f, 0.07f, 0.95f)
private val KEYBOARD_KEY_COLOR = Vector4f(0.2f, 0.2f, 0.25f, 1f)
private val KEYBOARD_LABEL_COLOR = Vector4f(1f, 1f, 1f, 1f)

/**
 * Records every visible canvas into the [UiDrawList] returned by [drawList] (screen pixels, origin top-left).
 * Canvases draw in ascending sortOrder; the renderer submits the list after the 3D scene.
 */
class UiRenderSystem(
    private val drawList: () -> UiDrawList?,
    private val strings: StringManager,
    private val font: () -> UiFont?,
    private val textures: (String) -> Texture?,
    /** The font for a [UITextComponent.fontPath]; null (not loadable) falls back to [font]. */
    private val fontFor: (String) -> UiFont? = { null },
    /** Picks the text for the device in use and expands its `{action:<id>}` into binding names; null: text as is. */
    private val actions: ActionPlaceholders? = null,
) : System() {
    override val runsInEditMode: Boolean get() = true

    override val phase = SystemPhase.RENDER

    private val canvases = query(UICanvasComponent::class)
    private val corners = FloatArray(8)

    /** Whether a visible canvas is drawn now, for a screen that hides the rest of the UI for a while. */
    var draws: (GameObject) -> Boolean = { true }

    override fun render(alpha: Float) {
        val list = drawList() ?: return
        draw(list, canvases.entities.filter(draws))
    }

    fun draw(list: UiDrawList, canvasObjects: List<GameObject>) {
        val menu = canvasObjects.mapNotNull { it.getComponent<UICanvasComponent>() }
            .filter { it.modal && it.shown }.maxOfOrNull { it.sortOrder }
        for (canvasGo in canvasObjects.sortedBy { it.getComponent<UICanvasComponent>()?.sortOrder ?: 0 }) {
            val belowMenu = canvasGo.getComponent<UICanvasComponent>()
                ?.let { menu != null && it.hiddenByModal && it.sortOrder < menu }
            if (belowMenu == true) continue
            val nodes = UiTree.elements(canvasGo)
            for (node in nodes) drawClipped(list, node)
            for (node in nodes) node.go.getComponent<UITextInputComponent>()?.let { t -> drawKeyboard(list, t, node) }
        }
    }

    private fun drawNode(list: UiDrawList, n: UiNodeRef) {
        val s = n.canvas.scale
        val r = n.element.rect
        val x = (r.x * s).roundToInt().toFloat()
        val y = (r.y * s).roundToInt().toFloat()
        val w = (r.w * s).roundToInt().toFloat()
        val h = (r.h * s).roundToInt().toFloat()
        val go = n.go
        val o = n.opacity

        go.getComponent<UIImageComponent>()?.let {
            if (!drawTurned(list, it, n)) drawImage(list, it, x, y, w, h, s, o)
        }
        go.getComponent<UIProgressBarComponent>()?.let { drawProgress(list, it, x, y, w, h, o) }
        go.getComponent<UISliderComponent>()?.let {
            drawSlider(list, it, x, y, w, h, if (n.interactable) o else o * DISABLED_SLIDER_ALPHA)
        }
        go.getComponent<UIButtonComponent>()?.let { drawButton(list, it, n, x, y, w, h, s) }
        go.getComponent<UIListComponent>()?.let { drawRows(list, it, x, y, w, h, s, o) }
        go.getComponent<UITextInputComponent>()?.let { drawTextInput(list, it, n, UiRectF(x, y, w, h)) }
        go.getComponent<UITextComponent>()?.let { t ->
            if (t.key.isNotEmpty()) {
                val text = resolve(t.key, t.args, t.quantity)
                val size = t.fontSize * s
                val shown = if (t.wrap) wrapped(t, text, w, size, s) else text
                label(list, shown, x, y, w, h, size, t.alignX, t.alignY, t.color, o, t.fontPath, TextEdge.of(t, s))
            }
        }
        if (n.element.focused) outline(list, x, y, w, h, 3f * s, focusColorOf(go), o)
    }

    private fun wrapped(t: UITextComponent, text: String, w: Float, size: Float, scale: Float): String {
        val f = fontOf(t.fontPath) ?: return text
        val lines = wrapTextLines(text, w) { f.measure(it, size) }
        t.extraHeight = (f.height(lines, size) - f.lineHeight(size)) / scale
        return lines
    }

    private fun fontOf(path: String?): UiFont? = path?.takeIf { it.isNotBlank() }?.let(fontFor) ?: font()

    private fun drawClipped(list: UiDrawList, n: UiNodeRef) {
        val clip = n.clip ?: return drawNode(list, n)
        val s = n.canvas.scale
        val x = (clip.x * s).roundToInt()
        val y = (clip.y * s).roundToInt()
        list.pushScissor(x, y, (clip.w * s).roundToInt(), (clip.h * s).roundToInt())
        drawNode(list, n)
        list.popScissor()
    }

    private fun focusColorOf(go: GameObject): Vector4f = go.getComponent<UIButtonComponent>()?.focusColor ?: FOCUS_DEFAULT_COLOR

    /**
     * The field, then the typed text (its end stays in view when it is wider than the field) or the placeholder,
     * and a caret after the text while the field takes typing or its keyboard is open.
     */
    private fun drawTextInput(list: UiDrawList, t: UITextInputComponent, n: UiNodeRef, px: UiRectF) {
        val s = n.canvas.scale
        val o = n.opacity
        quad(list, px.x, px.y, px.w, px.h, t.fieldColor, o)
        val pad = 12f * s
        val x = px.x + pad
        val innerW = px.w - 2 * pad
        val cellH = t.fontSize * s
        if (t.text.isEmpty() && t.placeholderKey.isNotEmpty()) {
            val hint = Vector4f(t.textColor).also { it.w *= UITextInputComponent.PLACEHOLDER_ALPHA }
            label(list, expand(strings.getString(t.placeholderKey)), x, px.y, innerW, px.h, cellH, 0f, 0.5f, hint, o)
        }
        val f = font() ?: return
        val typed = UiTextEditing.oneLine(t.text)
        val textW = if (typed.isEmpty()) 0f else f.measure(typed, cellH)
        if (typed.isNotEmpty()) {
            label(list, typed, x, px.y, innerW, px.h, cellH, if (textW > innerW) 1f else 0f, 0.5f, t.textColor, o)
        }
        if (t.typing || t.keyboardOpen) {
            val caretH = f.lineHeight(cellH)
            quad(list, x + minOf(textW, innerW), px.y + (px.h - caretH) / 2f, maxOf(2f, 2f * s), caretH, t.textColor, o)
        }
    }

    private fun drawKeyboard(list: UiDrawList, t: UITextInputComponent, n: UiNodeRef) {
        val state = t.keyboard ?: return
        val s = n.canvas.scale
        val o = n.opacity
        val panel = UiOnScreenKeyboard.panelRect(n.canvas.rootRect)
        quad(list, panel.x * s, panel.y * s, panel.w * s, panel.h * s, KEYBOARD_PANEL_COLOR, o)
        val selected = UiOnScreenKeyboard.keyAt(state)
        for ((key, r) in UiOnScreenKeyboard.keyRects(panel)) {
            val kx = r.x * s
            val ky = r.y * s
            val kw = r.w * s
            val kh = r.h * s
            quad(list, kx, ky, kw, kh, if (key == selected) FOCUS_DEFAULT_COLOR else KEYBOARD_KEY_COLOR, o)
            val text = key.action.labelKey?.let { strings.getString(it) }
                ?: UiOnScreenKeyboard.charOf(key, state.lowerCase).toString()
            val labelColor = if (key == selected) KEYBOARD_PANEL_COLOR else KEYBOARD_LABEL_COLOR
            label(list, text, kx, ky, kw, kh, kh * 0.55f, 0.5f, 0.5f, labelColor, o)
        }
    }

    private fun resolve(key: String, args: List<String>, quantity: Int? = null): String =
        expand(UiTextArgs.text(strings, actions?.keyFor(key) ?: key, args, quantity))

    private fun expand(text: String): String = actions?.expand(text) ?: text

    private fun textureOf(img: UIImageComponent): Texture? =
        img.texture ?: img.texturePath?.takeIf { it.isNotBlank() }?.let(textures)?.also { img.texture = it }

    /** Draws the whole image turned as its [UiPlacement] says, without 9-slice; false when it is upright. */
    private fun drawTurned(list: UiDrawList, img: UIImageComponent, n: UiNodeRef): Boolean {
        val placement = n.element.placement?.takeIf { it.arrow || it.angle != 0f } ?: return false
        val r = n.element.rect
        val s = n.canvas.scale
        val tex = textureOf(img)
        val shape = if (placement.arrow && tex == null) ARROWHEAD else FULL_RECT
        val sin = sin(placement.angle)
        val cos = cos(placement.angle)
        for (i in 0..3) {
            val dx = shape[2 * i] * r.w
            val dy = shape[2 * i + 1] * r.h
            corners[2 * i] = (r.centerX + dx * cos - dy * sin) * s
            corners[2 * i + 1] = (r.centerY + dx * sin + dy * cos) * s
        }
        list.drawCorners(corners, img.tint, n.opacity, tex)
        return true
    }

    private fun drawImage(list: UiDrawList, img: UIImageComponent, x: Float, y: Float, w: Float, h: Float, scale: Float, o: Float) {
        val tex = textureOf(img)
        val c = img.tint
        val sliced = img.sliceLeft > 0 || img.sliceTop > 0 || img.sliceRight > 0 || img.sliceBottom > 0
        if (tex != null && sliced) {
            list.drawNineSlice(
                x, y, w, h, tex, NineSliceInsets(img.sliceLeft, img.sliceTop, img.sliceRight, img.sliceBottom), scale,
                c.x, c.y, c.z, c.w * o,
            )
        } else {
            list.drawQuad(x, y, w, h, c.x, c.y, c.z, c.w * o, tex)
        }
    }

    private fun drawProgress(list: UiDrawList, p: UIProgressBarComponent, x: Float, y: Float, w: Float, h: Float, o: Float) {
        quad(list, x, y, w, h, p.backgroundColor, o)
        fill(list, p.value.coerceIn(0f, 1f), p.direction, x, y, w, h, p.fillColor, o)
    }

    private fun drawSlider(list: UiDrawList, s: UISliderComponent, x: Float, y: Float, w: Float, h: Float, o: Float) {
        quad(list, x, y, w, h, s.trackColor, o)
        fill(list, UiWidgetMath.fraction(s.value, s.min, s.max), UiFillDirection.LEFT_TO_RIGHT, x, y, w, h, s.fillColor, o)
    }

    private fun fill(list: UiDrawList, f: Float, dir: UiFillDirection, x: Float, y: Float, w: Float, h: Float, c: Vector4f, o: Float) {
        when (dir) {
            UiFillDirection.LEFT_TO_RIGHT -> quad(list, x, y, w * f, h, c, o)
            UiFillDirection.RIGHT_TO_LEFT -> quad(list, x + w * (1f - f), y, w * f, h, c, o)
            UiFillDirection.TOP_TO_BOTTOM -> quad(list, x, y, w, h * f, c, o)
            UiFillDirection.BOTTOM_TO_TOP -> quad(list, x, y + h * (1f - f), w, h * f, c, o)
        }
    }

    private fun drawButton(list: UiDrawList, b: UIButtonComponent, n: UiNodeRef, x: Float, y: Float, w: Float, h: Float, scale: Float) {
        val bg = when (uiButtonVisualOf(n.interactable, b.hovered, b.pressed, n.element.focused)) {
            UiButtonVisual.DISABLED -> b.disabledColor
            UiButtonVisual.PRESSED -> b.pressedColor
            UiButtonVisual.HOVER -> b.hoverColor
            UiButtonVisual.NORMAL -> b.normalColor
        }
        quad(list, x, y, w, h, bg, n.opacity)
        if (b.labelKey.isEmpty()) return
        val size = b.fontSize * scale
        if (b.onStep == null) {
            label(list, resolve(b.labelKey, b.labelArgs), x, y, w, h, size, 0.5f, 0.5f, b.labelColor, n.opacity)
        } else {
            drawStepper(list, b, UiRectF(x, y, w, h), size, n.opacity)
        }
    }

    /** The label between the two arrows, shrunk when a long translation would not fit. */
    private fun drawStepper(list: UiDrawList, b: UIButtonComponent, px: UiRectF, size: Float, o: Float) {
        val text = resolve(b.labelKey, b.labelArgs)
        val arrow = px.h * UI_STEP_ARROW_ASPECT
        val innerW = (px.w - 2 * arrow).coerceAtLeast(0f)
        val fitted = fittedSize(text, size, innerW, px.h)
        label(list, PREVIOUS_ARROW, px.x, px.y, arrow, px.h, size, 0.5f, 0.5f, b.labelColor, o)
        label(list, text, px.x + arrow, px.y, innerW, px.h, fitted, 0.5f, 0.5f, b.labelColor, o)
        label(list, NEXT_ARROW, px.right - arrow, px.y, arrow, px.h, size, 0.5f, 0.5f, b.labelColor, o)
    }

    /** [size], or the smaller one at which every line of [text] fits in [w] by [h]. */
    private fun fittedSize(text: String, size: Float, w: Float, h: Float): Float {
        val f = font() ?: return size
        val textW = f.measure(text, size)
        val textH = f.height(text, size)
        return size * minOf(if (textW > w) w / textW else 1f, if (textH > h) h / textH else 1f)
    }

    private fun drawRows(list: UiDrawList, l: UIListComponent, x: Float, y: Float, w: Float, h: Float, scale: Float, o: Float) {
        list.pushScissor(x.toInt(), y.toInt(), w.toInt(), h.toInt())
        val rowH = l.itemHeight * scale
        for (i in UiWidgetMath.visibleItems(l.shownItems.size, l.itemHeight, h / scale, l.scroll)) {
            val ry = y + (i * l.itemHeight - l.scroll) * scale
            if (i == l.selectedIndex) quad(list, x, ry, w, rowH, l.selectionColor, o)
            val item = l.shownItems[i]
            val text = resolve(item.key, item.args)
            val size = fittedSize(text, rowH * 0.7f, Float.MAX_VALUE, rowH)
            label(list, text, x + 8f * scale, ry, w - 16f * scale, rowH, size, 0f, 0.5f, l.textColor, o)
        }
        list.popScissor()
    }

    private fun quad(list: UiDrawList, x: Float, y: Float, w: Float, h: Float, c: Vector4f, o: Float) =
        list.drawQuad(x, y, w, h, c.x, c.y, c.z, c.w * o)

    private fun outline(list: UiDrawList, x: Float, y: Float, w: Float, h: Float, t: Float, c: Vector4f, o: Float) {
        quad(list, x, y, w, t, c, o)
        quad(list, x, y + h - t, w, t, c, o)
        quad(list, x, y + t, t, h - 2 * t, c, o)
        quad(list, x + w - t, y + t, t, h - 2 * t, c, o)
    }

    /**
     * Each line of [text] is aligned on its own by [alignX]; [alignY] places all of them as one block. The [edge] lies
     * under the letters of every line, and may reach out of the rect.
     */
    @Suppress("LongParameterList")
    private fun label(
        list: UiDrawList, text: String, x: Float, y: Float, w: Float, h: Float,
        cellH: Float, alignX: Float, alignY: Float, c: Vector4f, o: Float, fontPath: String? = null,
        edge: TextEdge? = null,
    ) {
        val f = fontOf(fontPath) ?: return
        if (text.isEmpty() || cellH <= 0f) return
        val firstTop = y + (h - f.height(text, cellH)) * alignY
        val reach = edge?.reach ?: 0
        list.pushScissor(x.toInt() - reach, y.toInt() - reach, w.toInt() + 2 * reach, h.toInt() + 2 * reach)
        val alpha = c.w * o
        val shadow = edge?.shadow
        if (shadow != null) {
            eachLine(f, text, x, firstTop, w, cellH, alignX) { line, px, py ->
                val sx = px + edge.shadowX
                val sy = py + edge.shadowY
                f.drawGrown(list, line, sx, sy, cellH, edge.width, shadow.x, shadow.y, shadow.z, shadow.w * alpha)
            }
        }
        val outline = edge?.outline
        if (outline != null) {
            eachLine(f, text, x, firstTop, w, cellH, alignX) { line, px, py ->
                f.drawGrown(list, line, px, py, cellH, edge.width, outline.x, outline.y, outline.z, outline.w * alpha)
            }
        }
        eachLine(f, text, x, firstTop, w, cellH, alignX) { line, px, py ->
            f.draw(list, line, px, py, cellH, c.x, c.y, c.z, alpha)
        }
        list.popScissor()
    }

    @Suppress("LongParameterList")
    private inline fun eachLine(
        f: UiFont, text: String, x: Float, firstTop: Float, w: Float, cellH: Float, alignX: Float,
        draw: (line: String, x: Float, y: Float) -> Unit,
    ) {
        var top = firstTop
        forEachTextLine(text) { start, end ->
            val line = text.substring(start, end)
            draw(line, (x + (w - f.measure(line, cellH)) * alignX).roundToInt().toFloat(), top.roundToInt().toFloat())
            top += f.lineHeight(cellH)
        }
    }
}

/** What a [UITextComponent] draws under its letters, in pixels; null colours are not drawn. */
private class TextEdge(
    val outline: Vector4f?, val width: Float, val shadow: Vector4f?, val shadowX: Float, val shadowY: Float,
) {
    val reach: Int get() = ceil(width + maxOf(abs(shadowX), abs(shadowY))).toInt()

    companion object {
        /** Null for a text without outline or shadow. */
        fun of(t: UITextComponent, scale: Float): TextEdge? {
            val outline = t.outlineColor.takeIf { t.outlineWidth > 0f && it.w > 0f }
            val shadow = t.shadowColor.takeIf { (t.shadowX != 0f || t.shadowY != 0f) && it.w > 0f }
            if (outline == null && shadow == null) return null
            val width = if (outline == null) 0f else t.outlineWidth * scale
            return TextEdge(outline, width, shadow, t.shadowX * scale, t.shadowY * scale)
        }
    }
}

/** Which colour a button shows. Pressed only while the pointer is still over it; keyboard/gamepad focus counts as hover. */
enum class UiButtonVisual {
    NORMAL, HOVER, PRESSED, DISABLED,
}

fun uiButtonVisualOf(interactable: Boolean, hovered: Boolean, pressed: Boolean, focused: Boolean): UiButtonVisual = when {
    !interactable -> UiButtonVisual.DISABLED
    pressed && hovered -> UiButtonVisual.PRESSED
    hovered || focused -> UiButtonVisual.HOVER
    else -> UiButtonVisual.NORMAL
}
