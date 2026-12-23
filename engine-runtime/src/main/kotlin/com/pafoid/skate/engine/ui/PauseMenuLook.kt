package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.getComponent

private const val MARGIN = 64f
private const val FIT_MARGIN = 24f
private const val PAGE_WIDTH = 760f
private const val PAGE_DIM = 0.15f

/**
 * Where the pause menu's panel sits. The main page keeps what the game authored; a group's page docks the panel to
 * the left under its own title and a light dim, so the player sees the skater, board and camera change behind it.
 */
internal class PauseMenuLook(root: GameObject) {
    private val canvas = root.getComponent<UICanvasComponent>()
    private val panel = PauseMenu.find(root, PauseMenu.PANEL)?.getComponent<UIElementComponent>()
    private val title = PauseMenu.find(root, PauseMenu.TITLE)?.getComponent<UITextComponent>()
    private val dim = PauseMenu.find(root, PauseMenu.DIM)?.getComponent<UIImageComponent>()

    private val authoredPanel = panel?.let(::PanelPlace)
    private val authoredTitle = title?.key
    private val authoredDim = dim?.tint?.w
    private val authoredMatch = canvas?.screenMatch
    private val authoredWidth = canvas?.referenceWidth ?: 0f
    private val authoredHeight = canvas?.referenceHeight ?: 0f

    /** [asOptions] gives the stock title its options text; a title the game wrote stays. */
    fun showMain(height: Float, asOptions: Boolean = false) {
        panel?.let { authoredPanel?.applyTo(it) }
        val stockOptions = asOptions && authoredTitle == PauseMenu.TITLE_KEY
        authoredTitle?.let { title?.key = if (stockOptions) PauseMenu.OPTIONS_TITLE_KEY else it }
        authoredDim?.let { dim?.tint?.w = it }
        fit(height)
    }

    fun showPage(group: String, height: Float) {
        panel?.placed(0f, 0.5f, MARGIN, 0f, PAGE_WIDTH, height)
        title?.key = PauseMenu.GROUP_LABEL_PREFIX + group
        authoredDim?.let { dim?.tint?.w = minOf(it, PAGE_DIM) }
        fit(height)
    }

    /** Everything as the game authored it, [height] included. */
    fun restore(height: Float) {
        showMain(height)
        val target = canvas ?: return
        target.referenceWidth = authoredWidth
        target.referenceHeight = authoredHeight
        authoredMatch?.let { target.screenMatch = it }
    }

    /** Scales the canvas down when the panel is taller than its reference screen, so no row ends off screen. */
    private fun fit(height: Float) {
        val element = panel ?: return
        element.height = height
        val target = canvas?.takeIf { it.scaleMode == UiScaleMode.SCALE_WITH_SCREEN } ?: return
        val needed = height + 2 * FIT_MARGIN
        val tooTall = needed > authoredHeight
        target.referenceHeight = if (tooTall) needed else authoredHeight
        target.referenceWidth = if (tooTall) element.width + 2 * MARGIN else authoredWidth
        authoredMatch?.let { target.screenMatch = if (tooTall) UiScreenMatch.EXPAND else it }
    }

    private class PanelPlace(e: UIElementComponent) {
        private val minX = e.anchorMinX
        private val minY = e.anchorMinY
        private val maxX = e.anchorMaxX
        private val maxY = e.anchorMaxY
        private val pivotX = e.pivotX
        private val pivotY = e.pivotY
        private val x = e.x
        private val y = e.y
        private val width = e.width

        fun applyTo(e: UIElementComponent) {
            e.anchors(minX, minY, maxX, maxY)
            e.pivotX = pivotX
            e.pivotY = pivotY
            e.x = x
            e.y = y
            e.width = width
        }
    }
}
