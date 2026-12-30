package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.components.AssetRef
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.Range
import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Vector4f
import kotlin.jvm.Transient as JvmTransient

/** Largest canvas extent the inspector lets a stretched element's negative size delta reach. */
const val UI_MAX_EXTENT = 16384.0

/** Root of a screen-space UI tree; its descendants carrying [UIElementComponent] belong to this canvas. */
@Suppress("LongParameterList")
@Serializable
class UICanvasComponent(
    var sortOrder: Int = 0,
    var scaleMode: UiScaleMode = UiScaleMode.SCALE_WITH_SCREEN,
    @Range(min = 1.0) var referenceWidth: Float = 1920f,
    @Range(min = 1.0) var referenceHeight: Float = 1080f,
    var match: Float = 0.5f,
    var visible: Boolean = true,
    /** A modal canvas takes all navigation input and traps focus. Only in one does the left stick move the focus. */
    var modal: Boolean = false,
) : Component() {
    /**
     * The focus moves to the widget the mouse moves onto, so one button at most is lit: a pointer at rest lights none
     * while the keyboard or gamepad drives. Off: the mouse moves the focus only by a click, and lights the button it is
     * over beside the focused one.
     */
    var pointerSelects: Boolean = true

    /** Not drawn while a [modal] canvas above it shows: a HUD or a help panel that would cover a menu. */
    var hiddenByModal: Boolean = false

    /** How a screen of another ratio than the reference is fitted. Canvases the editor creates use EXPAND. */
    var screenMatch: UiScreenMatch = UiScreenMatch.BLEND

    /** Keeps the root inside the display's safe area (clear of notches and system bars). */
    var useSafeArea: Boolean = true

    /** Narrowest root ratio (width / height); a taller screen centres a shorter root. 0 = no bound. */
    @Range(min = 0.0)
    var minAspect: Float = 0f

    /** Widest root ratio (width / height), e.g. 2.33 keeps a HUD inside 21:9 on a 32:9 screen. 0 = no bound. */
    @Range(min = 0.0)
    var maxAspect: Float = 0f

    /** Set by a system that shows and hides this canvas from game state; null: [visible] decides. Never saved. */
    @Transient @JvmTransient
    var computedVisible: Boolean? = null

    /** Whether the canvas shows: [computedVisible] when a system set it, else [visible]. */
    val shown: Boolean get() = computedVisible ?: visible

    @Transient @JvmTransient var scale: Float = 1f

    /** The whole screen in canvas units. */
    @Transient @JvmTransient var width: Float = 0f
    @Transient @JvmTransient var height: Float = 0f

    /** Where the root is laid out, in canvas units: the screen minus the safe area, bounded by the aspect limits. */
    @Transient @JvmTransient var rootRect: UiRectF = UiRectF(0f, 0f, 0f, 0f)
    /** Invoked when the cancel action fires while this canvas is the top input target. */
    @Transient @JvmTransient var onCancel: (() -> Unit)? = null
}

/**
 * Where a system puts an element for now, in place of its own rect transform and `visible`: [rect] is relative to the
 * parent's top-left corner, in canvas units. The element's image is drawn turned by [angle] radians clockwise around
 * the centre of [rect]. The element and its children are cut to [clip], in the same units as [rect]; null: not cut.
 */
data class UiPlacement(
    val rect: UiRectF,
    val visible: Boolean,
    val angle: Float = 0f,
    val clip: UiRectF? = null,
    /** An image without a texture is drawn as an arrowhead, which points up at an [angle] of 0. */
    val arrow: Boolean = false,
)

/** Rect transform and interaction flags shared by every UI element. See [UiNodeSpec] for the anchor semantics. */
@Suppress("LongParameterList")
@Serializable
class UIElementComponent(
    var anchorMinX: Float = 0f, var anchorMinY: Float = 0f,
    var anchorMaxX: Float = 0f, var anchorMaxY: Float = 0f,
    var pivotX: Float = 0f, var pivotY: Float = 0f,
    var x: Float = 0f, var y: Float = 0f,
    @Range(min = -UI_MAX_EXTENT) var width: Float = 100f, @Range(min = -UI_MAX_EXTENT) var height: Float = 100f,
    var layout: UiLayoutGroup = UiLayoutGroup(),
    var visible: Boolean = true,
    var interactable: Boolean = true,
    var opacity: Float = 1f,
    var zOrder: Int = 0,
) : Component() {
    /**
     * A button, slider or list that takes the keyboard/gamepad focus each time it shows: when the scene starts, or
     * when its panel or canvas is shown. So a menu opens focused and `ui.confirm` alone activates it.
     */
    var initialFocus: Boolean = false

    /** Resolved rect in canvas units; written by the layout system. */
    @Transient @JvmTransient var rect: UiRectF = UiRectF(0f, 0f, 0f, 0f)

    /** Set each frame on a map's markers by [UiMapSystem]; null: the element's own fields place it. Never saved. */
    @Transient @JvmTransient
    var placement: UiPlacement? = null

    /** Set by a system that shows and hides this element from game state. Never saved. */
    @Transient @JvmTransient
    var computedVisible: Boolean? = null

    /** Whether the element shows: its [placement] decides when it has one, then [computedVisible], then [visible]. */
    val shown: Boolean get() = placement?.visible ?: computedVisible ?: visible

    /**
     * Keyboard and gamepad directions look for the next widget among this element's children first, and leave it only
     * when there is none that way.
     */
    @Transient @JvmTransient
    var focusGroup: Boolean = false

    /** Set by the input system. */
    @Transient @JvmTransient var focused: Boolean = false

    /** Set by [requestFocus]; the input system gives this widget the focus the next frame it shows, then clears it. */
    @Transient @JvmTransient var focusRequested: Boolean = false

    /** Gives this button, slider or list the keyboard/gamepad focus at the next UI update where it is shown. */
    fun requestFocus() { focusRequested = true }

    fun anchors(minX: Float, minY: Float, maxX: Float, maxY: Float) = apply {
        anchorMinX = minX; anchorMinY = minY; anchorMaxX = maxX; anchorMaxY = maxY
    }

    /** Fixed-size element anchored (and pivoted) at one point of its parent. */
    fun placed(anchorX: Float, anchorY: Float, offsetX: Float, offsetY: Float, w: Float, h: Float) = apply {
        anchors(anchorX, anchorY, anchorX, anchorY)
        pivotX = anchorX; pivotY = anchorY
        x = offsetX; y = offsetY; width = w; height = h
    }

    fun stretched(left: Float = 0f, top: Float = 0f, right: Float = 0f, bottom: Float = 0f) = apply {
        anchors(0f, 0f, 1f, 1f)
        pivotX = 0.5f; pivotY = 0.5f
        x = (left - right) * 0.5f; y = (top - bottom) * 0.5f
        width = -(left + right); height = -(top + bottom)
    }
}

/**
 * Text drawn from a [StringManager] key; never holds user-visible literals. [args] fill the key's placeholders in
 * order; an arg written `@some.key` is that key's text in the current locale ([UiTextArgs]).
 * A line break in the text (`\n` in a strings file) starts a new line; the lines are aligned one by one.
 */
@Serializable
class UITextComponent(
    var key: String = "",
    var args: List<String> = emptyList(),
    @Contextual var color: Vector4f = Vector4f(1f, 1f, 1f, 1f),
    /** Line height in canvas units. */
    @Range(min = 1.0) var fontSize: Float = 32f,
    var alignX: Float = 0f,
    var alignY: Float = 0.5f,
    /** When set, [key] is a plural base (`key.one`, `key.few`, `key.other`, ...) chosen for this count in the current locale. */
    var quantity: Int? = null,
    /** A font asset (`engine:Fonts/VictorMono-Regular.ttf`, a project path) for this text; null uses the default UI font. */
    @AssetRef(AssetFolder.FONTS) var fontPath: String? = null,
) : Component() {
    @Contextual var outlineColor: Vector4f = Vector4f(0f, 0f, 0f, 1f)

    /**
     * Width of the edge drawn around the letters, in canvas units; 0 draws none. The font limits it, to about a tenth
     * of [fontSize] with the default import settings: a larger spread allows a wider one.
     */
    @Range(min = 0.0)
    var outlineWidth: Float = 0f

    /** Colour of a copy of the text (and its outline) drawn under it, moved by [shadowX] and [shadowY]. */
    @Contextual var shadowColor: Vector4f = Vector4f(0f, 0f, 0f, 0.6f)

    /** Canvas units to the right; no shadow is drawn while this and [shadowY] are 0. */
    var shadowX: Float = 0f

    /** Canvas units down. */
    var shadowY: Float = 0f

    /** Breaks a line wider than the element at its spaces, instead of cutting it. */
    @Transient @JvmTransient
    internal var wrap: Boolean = false

    /** Height of the lines after the first as last drawn with [wrap], in canvas units, for an owner that grows. */
    @Transient @JvmTransient
    internal var extraHeight: Float = 0f
}

/** Solid color and/or textured rect; 9-slice when any inset is positive. */
@Serializable
class UIImageComponent(
    @AssetRef(AssetFolder.TEXTURES) var texturePath: String? = null,
    @Contextual var tint: Vector4f = Vector4f(1f, 1f, 1f, 1f),
    var sliceLeft: Int = 0, var sliceTop: Int = 0, var sliceRight: Int = 0, var sliceBottom: Int = 0,
) : Component() {
    @Transient @JvmTransient var texture: Texture? = null
}

/** Width of a stepper button's arrow at each end ([UIButtonComponent.onStep]), relative to the button's height. */
const val UI_STEP_ARROW_ASPECT = 0.8f

/** Clickable element: draws its background per state and a centered label from [labelKey] and [labelArgs]. */
@Suppress("LongParameterList")
@Serializable
class UIButtonComponent(
    var labelKey: String = "",
    @Contextual var normalColor: Vector4f = Vector4f(0.2f, 0.2f, 0.25f, 0.9f),
    @Contextual var hoverColor: Vector4f = Vector4f(0.3f, 0.45f, 0.8f, 0.95f),
    @Contextual var pressedColor: Vector4f = Vector4f(0.12f, 0.2f, 0.45f, 1f),
    @Contextual var disabledColor: Vector4f = Vector4f(0.15f, 0.15f, 0.15f, 0.5f),
    @Contextual var focusColor: Vector4f = Vector4f(1f, 0.8f, 0.2f, 1f),
    @Contextual var labelColor: Vector4f = Vector4f(1f, 1f, 1f, 1f),
    @Range(min = 1.0) var fontSize: Float = 32f,
) : Component() {
    /** Fill [labelKey]'s placeholders like [UITextComponent.args]: `@some.key` args are localized too. */
    var labelArgs: List<String> = emptyList()

    @Transient @JvmTransient var hovered = false

    /** Changes the label at runtime (a script, a menu): it is drawn from the next frame. */
    fun setLabel(key: String, args: List<String> = emptyList()) {
        labelKey = key
        labelArgs = args.toList()
    }
    @Transient @JvmTransient var pressed = false
    @Transient @JvmTransient var onClick: (() -> Unit)? = null

    /**
     * Makes the button a stepper: Left calls it with -1 and Right with 1 while the button has the focus, a click on
     * its left arrow calls it with -1, and any other activation still calls [onClick]. Null: an ordinary button.
     */
    @Transient @JvmTransient var onStep: ((Int) -> Unit)? = null
}

@Serializable
class UISliderComponent(
    var min: Float = 0f,
    var max: Float = 1f,
    var value: Float = 0f,
    var step: Float = 0f,
    @Contextual var trackColor: Vector4f = Vector4f(0.15f, 0.15f, 0.15f, 0.9f),
    @Contextual var fillColor: Vector4f = Vector4f(0.9f, 0.6f, 0.1f, 1f),
) : Component() {
    @Transient @JvmTransient var dragging = false
    @Transient @JvmTransient var onValueChanged: ((Float) -> Unit)? = null

    /** True when [v], clamped and rounded to [step], is another value than before. */
    fun setValueFromUser(v: Float): Boolean {
        val snapped = UiWidgetMath.snap(v, min, max, step)
        if (snapped == value) return false
        value = snapped
        onValueChanged?.invoke(snapped)
        return true
    }
}

enum class UiFillDirection { LEFT_TO_RIGHT, RIGHT_TO_LEFT, BOTTOM_TO_TOP, TOP_TO_BOTTOM }

@Serializable
class UIProgressBarComponent(
    /** 0..1 */
    var value: Float = 0f,
    var direction: UiFillDirection = UiFillDirection.LEFT_TO_RIGHT,
    @Contextual var backgroundColor: Vector4f = Vector4f(0.1f, 0.1f, 0.1f, 0.8f),
    @Contextual var fillColor: Vector4f = Vector4f(0.2f, 0.8f, 0.3f, 1f),
) : Component()

@Serializable
class UiListItem(val key: String, val args: List<String> = emptyList())

/** Vertical scrolling list of text rows with a selection highlight. It shows [shownItems]. */
@Serializable
class UIListComponent(
    var items: List<UiListItem> = emptyList(),
    @Range(min = 1.0) var itemHeight: Float = 40f,
    var selectedIndex: Int = 0,
    var scroll: Float = 0f,
    @Contextual var selectionColor: Vector4f = Vector4f(0.9f, 0.6f, 0.1f, 0.6f),
    @Contextual var textColor: Vector4f = Vector4f(1f, 1f, 1f, 1f),
) : Component() {
    /** Rows a system computes from game data (a quest journal, a shop's stock), in place of [items]. Never saved. */
    @Transient @JvmTransient
    var computedItems: List<UiListItem>? = null

    /** The rows the list shows: [computedItems] when a system set them, else [items]. */
    val shownItems: List<UiListItem> get() = computedItems ?: items

    @Transient @JvmTransient var onSelected: ((Int) -> Unit)? = null
    @Transient @JvmTransient var onActivated: ((Int) -> Unit)? = null

    fun select(index: Int) {
        if (shownItems.isEmpty()) return
        val clamped = index.coerceIn(0, shownItems.size - 1)
        if (clamped != selectedIndex) {
            selectedIndex = clamped
            onSelected?.invoke(clamped)
        }
    }
}
