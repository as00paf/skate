package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.getComponent
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** One drawable/interactive element with state inherited from its ancestors. */
class UiNodeRef(
    val go: GameObject,
    val element: UIElementComponent,
    val canvas: UICanvasComponent,
    /** Product of the opacities of the element and all its UI ancestors. */
    val opacity: Float,
    /** Whether the element and every UI ancestor are interactable. */
    val interactable: Boolean,
    /** What the element is cut to, in canvas units: its own [UiPlacement.clip], or that of a UI ancestor. */
    val clip: UiRectF? = null,
) {
    /** Whether the element is drawn at ([x], [y]) (canvas units): turned and cut as its [UiPlacement] says. */
    fun covers(x: Float, y: Float): Boolean {
        val r = element.rect
        val angle = element.placement?.angle ?: 0f
        val dx = x - r.centerX
        val dy = y - r.centerY
        val alongWidth = dx * cos(angle) + dy * sin(angle)
        val alongHeight = dy * cos(angle) - dx * sin(angle)
        return clip?.contains(x, y) != false && abs(alongWidth) <= r.w / 2f && abs(alongHeight) <= r.h / 2f
    }
}

object UiTree {
    /** Visible elements of [canvasGo] in draw order (parents first; siblings by zOrder, then hierarchy order). */
    fun elements(canvasGo: GameObject): List<UiNodeRef> {
        val canvas = canvasGo.getComponent<UICanvasComponent>() ?: return emptyList()
        if (!canvas.shown) return emptyList()
        val out = ArrayList<UiNodeRef>()
        val root = canvasGo.getComponent<UIElementComponent>()
        if (root == null) {
            collect(canvasGo, canvas, null, out)
        } else if (root.shown) {
            val node = UiNodeRef(canvasGo, root, canvas, root.opacity, root.interactable)
            out.add(node)
            collect(canvasGo, canvas, node, out)
        }
        return out
    }

    /** A child with its own canvas is a separate tree, laid out and drawn by itself. */
    private fun GameObject.isNestedCanvas() = getComponent<UICanvasComponent>() != null

    private fun collect(parent: GameObject, canvas: UICanvasComponent, from: UiNodeRef?, out: MutableList<UiNodeRef>) {
        for (child in parent.children.sortedBy { it.getComponent<UIElementComponent>()?.zOrder ?: 0 }) {
            if (!child.isEnabled || child.isDead || child.isNestedCanvas()) continue
            val e = child.getComponent<UIElementComponent>() ?: continue
            if (!e.shown) continue
            val opacity = (from?.opacity ?: 1f) * e.opacity
            val interactable = from?.interactable != false && e.interactable
            val node = UiNodeRef(child, e, canvas, opacity, interactable, clipOf(e, canvas, from))
            out.add(node)
            collect(child, canvas, node, out)
        }
    }

    private fun clipOf(e: UIElementComponent, canvas: UICanvasComponent, from: UiNodeRef?): UiRectF? {
        val own = e.placement?.clip ?: return from?.clip
        val parent = from?.element?.rect ?: canvas.rootRect
        return UiRectF(parent.x + own.x, parent.y + own.y, own.w, own.h)
    }

    /** Layout spec for the canvas subtree; hidden elements are still laid out so toggling visibility never shifts siblings. */
    fun spec(canvasGo: GameObject): UiNodeSpec =
        canvasGo.getComponent<UIElementComponent>()?.let { nodeSpec(canvasGo, it) }
            ?: UiNodeSpec(canvasGo.uId, children = childSpecs(canvasGo))

    /** Whether the canvas object carries its own rect, which is then anchored inside the screen instead of filling it. */
    fun hasRootElement(canvasGo: GameObject) = canvasGo.getComponent<UIElementComponent>() != null

    private fun nodeSpec(go: GameObject, e: UIElementComponent): UiNodeSpec {
        val placed = e.placement?.rect
        if (placed != null) {
            return UiNodeSpec(
                go.uId, x = placed.x, y = placed.y, width = placed.w, height = placed.h,
                layout = e.layout, children = childSpecs(go),
            )
        }
        return UiNodeSpec(
            go.uId,
            e.anchorMinX, e.anchorMinY, e.anchorMaxX, e.anchorMaxY,
            e.pivotX, e.pivotY, e.x, e.y, e.width, e.height,
            e.layout, childSpecs(go),
        )
    }

    private fun childSpecs(parent: GameObject): List<UiNodeSpec> =
        parent.children.filter { !it.isDead && !it.isNestedCanvas() }.mapNotNull { child ->
            val e = child.getComponent<UIElementComponent>() ?: return@mapNotNull null
            nodeSpec(child, e)
        }

    /** Hash of everything that influences layout, so unchanged trees are not re-resolved. */
    fun layoutSignature(canvasGo: GameObject, screenW: Int, screenH: Int): Int {
        var h = 31 * screenW + screenH
        fun hash(c: GameObject, e: UIElementComponent) {
            h = 31 * h + c.uId
            h = 31 * h + System.identityHashCode(e)
            h = 31 * h + e.layout.hashCode()
            h = 31 * h + e.placement?.rect.hashCode()
            for (f in floatArrayOf(
                e.anchorMinX, e.anchorMinY, e.anchorMaxX, e.anchorMaxY, e.pivotX, e.pivotY, e.x, e.y, e.width, e.height,
            )) h = 31 * h + f.toRawBits()
        }
        fun visit(go: GameObject) {
            for (c in go.children) {
                if (c.isNestedCanvas()) continue
                val e = c.getComponent<UIElementComponent>() ?: continue
                hash(c, e)
                visit(c)
            }
        }
        canvasGo.getComponent<UIElementComponent>()?.let { hash(canvasGo, it) }
        val canvas = canvasGo.getComponent<UICanvasComponent>()
        if (canvas != null) {
            h = 31 * h + canvas.scaleMode.ordinal
            h = 31 * h + canvas.referenceWidth.toRawBits()
            h = 31 * h + canvas.referenceHeight.toRawBits()
            h = 31 * h + canvas.match.toRawBits()
            h = 31 * h + canvas.screenMatch.ordinal
            h = 31 * h + canvas.useSafeArea.hashCode()
            h = 31 * h + canvas.minAspect.toRawBits()
            h = 31 * h + canvas.maxAspect.toRawBits()
        }
        visit(canvasGo)
        return h
    }
}
