package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.requireComponent
import kotlin.math.abs

/** Resolves canvas scale and element rects; only re-resolves a canvas when its layout inputs changed. */
class UiLayoutSystem(
    private val screen: () -> UiScreenSize,
    private val dpiScale: () -> Float = { 1f },
) : System() {
    override val runsInEditMode: Boolean get() = true

    override val phase = SystemPhase.LATE_UPDATE
    override val runsWhilePaused get() = true

    private val canvases = query(UICanvasComponent::class)
    private val signatures = HashMap<Int, Int>()

    override fun update(dt: Float) {
        val size = screen()
        canvases.forEach { layoutCanvas(it, size) }
    }

    fun layoutCanvas(canvasGo: GameObject, size: UiScreenSize) {
        val canvas = canvasGo.getComponent<UICanvasComponent>() ?: return
        if (size.width <= 0 || size.height <= 0) return
        UiRequirements.repairTree(canvasGo)
        val dpi = dpiScale()
        val safe = if (canvas.useSafeArea) size.safe else UiInsets.NONE
        val tree = UiTree.layoutSignature(canvasGo, size.width, size.height)
        val signature = 31 * (31 * tree + dpi.toRawBits()) + safe.hashCode()
        if (signatures[canvasGo.uId] == signature) return
        signatures[canvasGo.uId] = signature

        val area = UiCanvasScaler.rootArea(
            size.width.toFloat(), size.height.toFloat(), safe, canvas.minAspect, canvas.maxAspect,
        )
        canvas.scale = UiCanvasScaler.scale(canvas, area.w, area.h, dpi)
        val s = canvas.scale
        canvas.width = size.width / s
        canvas.height = size.height / s
        canvas.rootRect = UiRectF(area.x / s, area.y / s, area.w / s, area.h / s)
        val rects = UiLayout.resolve(UiTree.spec(canvasGo), canvas.rootRect, UiTree.hasRootElement(canvasGo))
        canvasGo.getComponent<UIElementComponent>()?.let { e -> rects[canvasGo.uId]?.let { e.rect = it } }
        assign(canvasGo, rects)
    }

    private fun assign(parent: GameObject, rects: Map<Int, UiRectF>) {
        for (child in parent.children) {
            if (child.getComponent<UICanvasComponent>() != null) continue
            val e = child.getComponent<UIElementComponent>() ?: continue
            rects[child.uId]?.let { e.rect = it }
            assign(child, rects)
        }
    }
}

private fun GameObject.isWidget() =
    getComponent<UIButtonComponent>() != null || getComponent<UISliderComponent>() != null ||
        getComponent<UIListComponent>() != null || getComponent<UITextInputComponent>() != null

/** Hit-testing, hover/press, focus and gamepad/keyboard navigation for the active canvases. */
class UiInputSystem(private val source: UiInputSource) : System() {
    override val runsInEditMode: Boolean get() = true

    override val phase = SystemPhase.LATE_UPDATE
    override val runsAfter get() = listOf(UiLayoutSystem::class)
    override val runsWhilePaused get() = true

    private val canvases = query(UICanvasComponent::class)

    /**
     * Called when pause (Esc / gamepad Start) fires and no active canvas handles cancel: the pause menu opens this
     * way. With a dialog open (a canvas with `onCancel`, the pause menu included) pause backs out of it instead, so
     * Start and Esc also close the pause menu. Cancel alone (gamepad B) never pauses.
     */
    var onPause: (() -> Unit)? = null

    /**
     * Where every button activation publishes [UiButtonClicked], every move of a slider [UiSliderChanged], every frame
     * whose focus moved one [UiFocusChanged] and every frame whose pointer went to another widget one [UiHoverChanged];
     * null publishes nothing.
     */
    var events: EventSystem? = null

    /** True while UI is being authored (editor, not playing): modal canvases must not trap input then. */
    var authoring: () -> Boolean = { false }

    var focusedId: Int? = null
        private set

    /** The object [focusedId] named at the end of the last frame, so [UiFocusChanged] can carry a removed widget. */
    private var focusedObject: GameObject? = null

    /** The widget under the pointer at the end of the last frame, for [UiHoverChanged]. */
    private var hoveredObject: GameObject? = null

    /** What the last frame lit; cleared first each frame, as its canvas may be hidden or behind a dialog by then. */
    private var litButton: UIButtonComponent? = null
    private var litElement: UIElementComponent? = null

    /** True while the pointer is over a widget or a modal canvas is open, so gameplay can ignore that input. */
    var consumedInput = false
        private set

    /** True while a text input has the focus, so typed keys go to it. */
    var typing = false
        private set

    private var pressedId: Int? = null

    /** Widgets shown last frame, so an [UIElementComponent.initialFocus] widget that just appeared takes the focus. */
    private var shownIds: Set<Int> = emptySet()
    private var sliderId: Int? = null

    /** The text input whose on-screen keyboard is open, so it closes when that field loses the focus or hides. */
    private var keyboardField: UITextInputComponent? = null

    /** The text input the last click landed on: a second click on it opens its on-screen keyboard. */
    private var clickedTextId: Int? = null
    private var lastPointer: Pair<Float, Float>? = null
    private var lastScreen: UiScreenSize? = null

    /** The size the pointer's pixels are in, so that a resize does not count as a mouse move; null when unknown. */
    var screen: () -> UiScreenSize? = { null }

    /**
     * True while the mouse or a finger drives the UI. Then the highlight follows the pointer only; the focus outline
     * (and its hover colour) shows again once keyboard/gamepad navigation is used.
     */
    private var pointerActive = false

    /**
     * Runs only while the scene plays (editor Play, or the game), or while a modal canvas is open outside authoring.
     * In the editor's edit mode the viewport belongs to the rect gizmo, so widgets show their normal state.
     */
    override fun update(dt: Float) {
        val all = canvases.entities
        val modalOpen = !authoring() && all.any { go ->
            go.getComponent<UICanvasComponent>()?.let { it.shown && it.modal } == true
        }
        if (!scene.isRunning && !modalOpen) {
            reset(all)
            return
        }
        process(all, source.frame(dt))
    }

    /** Clears transient widget state so nothing stays hovered/pressed after Play stops. */
    fun reset(canvasObjects: List<GameObject>) {
        consumedInput = false
        typing = false
        shownIds = emptySet()
        source.idle()
        clearHighlight()
        hoveredObject = null
        if (listOf(pressedId, sliderId, lastPointer, focusedId, keyboardField).all { it == null }) return
        for (n in canvasObjects.flatMap { UiTree.elements(it) }) {
            n.element.focused = false
            n.go.getComponent<UIButtonComponent>()?.let { it.hovered = false; it.pressed = false }
            n.go.getComponent<UISliderComponent>()?.dragging = false
            n.go.getComponent<UITextInputComponent>()?.let { it.keyboard = null; it.typing = false }
        }
        closeKeyboard()
        clickedTextId = null
        pressedId = null
        sliderId = null
        lastPointer = null
        focusedId = null
        focusedObject = null
        pointerActive = false
    }

    fun process(canvasObjects: List<GameObject>, f: UiInputFrame) {
        val active = activeCanvases(canvasObjects)
        val modal = active.any { it.getComponent<UICanvasComponent>()?.modal == true }
        val nodes = active.flatMap { UiTree.elements(it) }
        val widgets = nodes.filter { it.interactable && it.go.isWidget() }
        val byId = widgets.associateBy { it.go.uId }

        clearHighlight()
        if (focusedId !in byId) focusedId = null

        val lifted = f.touch && !f.pointerDown
        val dragged = sliderId?.takeIf { f.pointerDown }?.let { byId[it] }
        val hit = dragged ?: if (lifted && !f.pointerReleased) null else widgetAt(widgets, f)
        val hovered = hit.takeUnless { lifted }
        val moved = pointerMoved(f)
        consumedInput = hit != null || modal

        if (moved || f.pointerPressed) pointerActive = true
        val stepped = f.next || f.previous || f.confirm
        if (stepped || directions(f, modal).isNotEmpty()) pointerActive = false
        if (pointerActive && keyboardField == null) {
            hovered?.takeIf { it.canvas.pointerSelects }?.let { focusedId = it.go.uId }
        }
        applyFocusRequests(widgets, f)
        val keyboardNode = keyboardField?.let { open ->
            focusedId?.let { byId[it] }?.takeIf { it.go.getComponent<UITextInputComponent>() === open }
        }
        if (keyboardNode == null) closeKeyboard()
        if (focusedId == null && modal) focusedId = UiFocusNavigator.navigate(null, focusables(widgets), UiDirection.DOWN)

        if (keyboardNode != null) {
            consumedInput = true
            handleKeyboard(keyboardNode, f)
        } else {
            val clickedNothing = f.pointerPressed && hit == null && !modal
            if (clickedNothing && textInput(byId) != null) focusedId = null
            handlePointer(hit, byId, f)
            handleTyping(byId, f)
            handleNavigation(widgets, byId, f, directions(f, modal))

            if (f.pause || f.cancel) {
                val onCancel = active.lastOrNull { it.getComponent<UICanvasComponent>()?.onCancel != null }
                    ?.getComponent<UICanvasComponent>()?.onCancel
                if (onCancel != null) onCancel() else if (f.pause) onPause?.invoke()
            }
        }
        for (n in nodes) n.go.getComponent<UITextInputComponent>()?.typing = n.go.uId == focusedId && n.go.uId in byId
        typing = textInput(byId) != null
        if (typing) consumedInput = true

        highlight(hovered, byId)
        publishHover(hovered?.go)
        publishFocus(byId)
    }

    /** The stick belongs to the game until a modal canvas or the on-screen keyboard takes the input. */
    private fun directions(f: UiInputFrame, modal: Boolean): Set<UiDirection> =
        if (modal || keyboardField != null) f.navigate else f.navigateWithoutStick

    private fun widgetAt(widgets: List<UiNodeRef>, f: UiInputFrame): UiNodeRef? =
        widgets.lastOrNull { pxRect(it).contains(f.pointerX, f.pointerY) }

    private fun clearHighlight() {
        litButton?.hovered = false
        litElement?.focused = false
        litButton = null
        litElement = null
    }

    /** Lights the focused widget: as hovered while the pointer drives and is over it, else with the focus outline. */
    private fun highlight(hovered: UiNodeRef?, byId: Map<Int, UiNodeRef>) {
        if (hovered != null) {
            val selected = pointerActive && hovered.go.uId == focusedId
            if (selected || !hovered.canvas.pointerSelects) {
                litButton = hovered.go.getComponent<UIButtonComponent>()?.also { it.hovered = true }
            }
        }
        if (!pointerActive) litElement = focusedId?.let { byId[it] }?.element?.also { it.focused = true }
    }

    private fun publishHover(current: GameObject?) {
        val previous = hoveredObject
        hoveredObject = current
        if (previous !== current) events?.publish(UiHoverChanged(previous, current))
    }

    private fun textInput(byId: Map<Int, UiNodeRef>): UITextInputComponent? =
        focusedId?.let { byId[it] }?.go?.getComponent<UITextInputComponent>()

    private fun pointerMoved(f: UiInputFrame): Boolean {
        val to = screen()
        val from = lastScreen.also { lastScreen = to }
        val last = lastPointer.also { lastPointer = f.pointerX to f.pointerY } ?: return false
        val resized = from != null && to != null && from != to
        val x = if (resized) last.first * to.width / from.width else last.first
        val y = if (resized) last.second * to.height / from.height else last.second
        val slack = if (resized) RESIZE_SLACK_PX else 0f
        return abs(f.pointerX - x) > slack || abs(f.pointerY - y) > slack
    }

    /**
     * An [UIElementComponent.initialFocus] widget that was not shown last frame, then a [UIElementComponent.requestFocus]
     * call, takes the focus (the last one in draw order wins) and shows the focus outline even after mouse use, but not
     * after a touch.
     */
    private fun applyFocusRequests(widgets: List<UiNodeRef>, f: UiInputFrame) {
        val shown = widgets.mapTo(HashSet()) { it.go.uId }
        val target = widgets.lastOrNull { it.element.focusRequested }
            ?: widgets.lastOrNull { it.element.initialFocus && it.go.uId !in shownIds }
        widgets.forEach { it.element.focusRequested = false }
        shownIds = shown
        if (target != null) {
            focusedId = target.go.uId
            pointerActive = pointerActive && f.touch
        }
    }

    /** Compares against the last frame's end, so a focus that moves and comes back within one frame publishes nothing. */
    private fun publishFocus(byId: Map<Int, UiNodeRef>) {
        val previous = focusedObject
        val current = focusedId?.let { byId[it]?.go }
        focusedObject = current
        if (previous !== current) events?.publish(UiFocusChanged(previous, current))
    }

    private fun click(go: GameObject) {
        val button = go.getComponent<UIButtonComponent>() ?: return
        button.onClick?.invoke()
        events?.publish(UiButtonClicked(go))
    }

    private fun clickAt(node: UiNodeRef, pointerX: Float) {
        val step = node.go.getComponent<UIButtonComponent>()?.onStep
        val rect = pxRect(node)
        if (step != null && pointerX < rect.x + rect.h * UI_STEP_ARROW_ASPECT) step(-1) else click(node.go)
    }

    private fun activeCanvases(all: List<GameObject>): List<GameObject> {
        val visible = all.filter { it.getComponent<UICanvasComponent>()?.shown == true }
            .sortedBy { it.requireComponent<UICanvasComponent>().sortOrder }
        val topModal = visible.lastOrNull { it.requireComponent<UICanvasComponent>().modal }
        return if (topModal != null) listOf(topModal) else visible
    }

    private fun pxRect(n: UiNodeRef): UiRectF {
        val r = n.element.rect
        val s = n.canvas.scale
        return UiRectF(r.x * s, r.y * s, r.w * s, r.h * s)
    }

    private fun focusables(widgets: List<UiNodeRef>) = widgets.map { UiFocusable(it.go.uId, pxRect(it)) }

    private fun handlePointer(hit: UiNodeRef?, byId: Map<Int, UiNodeRef>, f: UiInputFrame) {
        if (f.pointerPressed && hit != null) {
            focusedId = hit.go.uId
            hit.go.getComponent<UITextInputComponent>()?.let { field ->
                if (clickedTextId == hit.go.uId) openKeyboard(field)
                clickedTextId = hit.go.uId
            }
            hit.go.getComponent<UIButtonComponent>()?.let { it.pressed = true; pressedId = hit.go.uId }
            hit.go.getComponent<UISliderComponent>()?.let { it.dragging = true; sliderId = hit.go.uId }
            hit.go.getComponent<UIListComponent>()?.let { list ->
                val row = (((f.pointerY - pxRect(hit).y) / hit.canvas.scale + list.scroll) / list.itemHeight).toInt()
                if (row in list.shownItems.indices) {
                    if (row == list.selectedIndex) list.onActivated?.invoke(row) else list.select(row)
                }
            }
        }
        sliderId?.let { id ->
            val node = byId[id]
            val slider = node?.go?.getComponent<UISliderComponent>()
            if (node != null && slider != null && f.pointerDown) {
                val r = pxRect(node)
                val fraction = UiWidgetMath.trackFraction(f.pointerX, r.x, r.w)
                slide(node.go, slider, UiWidgetMath.valueFromFraction(fraction, slider.min, slider.max, slider.step))
            }
        }
        if (f.pointerReleased || !f.pointerDown && (pressedId != null || sliderId != null)) {
            val clicked = pressedId?.takeIf { it == hit?.go?.uId }?.let { byId[it] }
            pressedId?.let { byId[it]?.go?.getComponent<UIButtonComponent>()?.pressed = false }
            sliderId?.let { byId[it]?.go?.getComponent<UISliderComponent>()?.dragging = false }
            pressedId = null
            sliderId = null
            clicked?.let { clickAt(it, f.pointerX) }
        }
        if (f.scrollY != 0f) {
            hit?.go?.getComponent<UIListComponent>()?.let { list ->
                val viewport = hit.element.rect.h
                val max = (list.shownItems.size * list.itemHeight - viewport).coerceAtLeast(0f)
                list.scroll = (list.scroll - f.scrollY * list.itemHeight).coerceIn(0f, max)
            }
        }
    }

    private fun handleNavigation(
        widgets: List<UiNodeRef>,
        byId: Map<Int, UiNodeRef>,
        f: UiInputFrame,
        directions: Set<UiDirection>,
    ) {
        val candidates = focusables(widgets)
        for (d in UiDirection.values()) {
            if (d in directions) step(widgets, focusedId?.let { byId[it] }, d)
        }
        if (f.next) focusedId = UiFocusNavigator.cycle(focusedId, candidates, true)
        if (f.previous) focusedId = UiFocusNavigator.cycle(focusedId, candidates, false)
        if (f.confirm) {
            focusedId?.let { byId[it]?.go }?.let { activate(it, f.gamepad) }
        }
        if (focusedId != clickedTextId) clickedTextId = null
    }

    private fun step(widgets: List<UiNodeRef>, current: UiNodeRef?, d: UiDirection) {
        if (current != null && adjustInPlace(current, d)) return
        val from = current?.let { UiFocusable(it.go.uId, pxRect(it)) }
        val group = current?.go?.parent?.takeIf { it.getComponent<UIElementComponent>()?.focusGroup == true }
        val near = if (group == null) emptyList() else focusables(widgets.filter { it.go.parent === group })
        val next = UiFocusNavigator.navigate(from, near, d) ?: UiFocusNavigator.navigate(from, focusables(widgets), d)
        next?.let { focusedId = it }
    }

    /** Confirm on the focused widget. On a text input, gamepad confirm opens the on-screen keyboard; Enter submits. */
    private fun activate(go: GameObject, gamepad: Boolean) {
        click(go)
        go.getComponent<UIListComponent>()?.let { it.onActivated?.invoke(it.selectedIndex) }
        val field = go.getComponent<UITextInputComponent>() ?: return
        if (gamepad) openKeyboard(field) else submit(go, field)
    }

    /** Typed text and Backspace go to the focused text input. */
    private fun handleTyping(byId: Map<Int, UiNodeRef>, f: UiInputFrame) {
        val field = textInput(byId) ?: return
        type(field, f)
    }

    private fun type(field: UITextInputComponent, f: UiInputFrame) {
        if (f.typed.isEmpty() && !f.erase) return
        var text = UiTextEditing.type(field.text, f.typed, field.maxLength)
        if (f.erase) text = UiTextEditing.erase(text)
        field.setTextFromUser(text)
    }

    private fun openKeyboard(field: UITextInputComponent) {
        if (keyboardField !== field) closeKeyboard()
        if (field.keyboard == null) field.keyboard = UiKeyboardState()
        keyboardField = field
    }

    private fun closeKeyboard() {
        keyboardField?.keyboard = null
        keyboardField = null
    }

    private fun submit(go: GameObject, field: UITextInputComponent) {
        field.onSubmitted?.invoke(field.text)
        events?.publish(UiTextSubmitted(go, field.text))
    }

    /**
     * While the on-screen keyboard is open it takes the frame's input: directions move its cursor, confirm presses
     * the key, a click presses the key under the pointer (a click away from it and its field closes it), cancel
     * closes it, pause (Start) closes it and submits. Typed text and Backspace still reach the field.
     */
    private fun handleKeyboard(node: UiNodeRef, f: UiInputFrame) {
        val field = node.go.getComponent<UITextInputComponent>() ?: return
        val state = field.keyboard ?: return
        val pointer = if (f.pointerPressed) keyboardClick(node, field, state, f) else UiKeyResult.NONE
        for (d in UiDirection.values()) if (d in f.navigate) UiOnScreenKeyboard.move(state, d)
        val confirmed = f.confirm && (!f.gamepad || pressSelected(field, state) == UiKeyResult.CLOSED)
        type(field, f)
        val done = pointer == UiKeyResult.CLOSED || confirmed || f.pause
        if (done || f.cancel || pointer == UiKeyResult.DISMISSED) closeKeyboard()
        if (done) submit(node.go, field)
    }

    /** A click on a key presses it; a click away from the keyboard and its field dismisses the keyboard. */
    private fun pressSelected(field: UITextInputComponent, state: UiKeyboardState) =
        UiOnScreenKeyboard.press(field, state, UiOnScreenKeyboard.keyAt(state))

    private fun keyboardClick(
        node: UiNodeRef,
        field: UITextInputComponent,
        state: UiKeyboardState,
        f: UiInputFrame,
    ): UiKeyResult {
        val panel = UiOnScreenKeyboard.panelRect(node.canvas.rootRect)
        val cx = f.pointerX / node.canvas.scale
        val cy = f.pointerY / node.canvas.scale
        val key = UiOnScreenKeyboard.hit(panel, cx, cy)
        if (key != null) {
            state.row = key.first
            state.index = key.second
            return pressSelected(field, state)
        }
        val away = !panel.contains(cx, cy) && !node.element.rect.contains(cx, cy)
        return if (away) UiKeyResult.DISMISSED else UiKeyResult.NONE
    }

    private fun slide(go: GameObject, slider: UISliderComponent, value: Float) {
        if (slider.setValueFromUser(value)) events?.publish(UiSliderChanged(go, slider.value))
    }

    private fun stepInPlace(step: (Int) -> Unit, d: UiDirection): Boolean {
        if (d != UiDirection.LEFT && d != UiDirection.RIGHT) return false
        step(if (d == UiDirection.RIGHT) 1 else -1)
        return true
    }

    /**
     * Sliders and stepper buttons consume left/right and lists consume up/down while there is room to move; returns
     * true if consumed.
     */
    private fun adjustInPlace(node: UiNodeRef, d: UiDirection): Boolean {
        node.go.getComponent<UIButtonComponent>()?.onStep?.let { return stepInPlace(it, d) }
        node.go.getComponent<UISliderComponent>()?.let { s ->
            if (d != UiDirection.LEFT && d != UiDirection.RIGHT) return false
            val step = if (s.step > 0f) s.step else (s.max - s.min) / 20f
            slide(node.go, s, s.value + if (d == UiDirection.RIGHT) step else -step)
            return true
        }
        node.go.getComponent<UIListComponent>()?.let { l ->
            if (d != UiDirection.UP && d != UiDirection.DOWN) return false
            val target = l.selectedIndex + if (d == UiDirection.DOWN) 1 else -1
            if (target !in l.shownItems.indices) return false
            l.select(target)
            l.scroll = UiWidgetMath.scrollToItem(target, l.shownItems.size, l.itemHeight, node.element.rect.h, l.scroll)
            return true
        }
        return false
    }
}

private const val RESIZE_SLACK_PX = 1f
