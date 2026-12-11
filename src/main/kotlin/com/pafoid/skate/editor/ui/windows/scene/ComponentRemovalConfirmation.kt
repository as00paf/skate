package com.pafoid.skate.editor.ui.windows.scene

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Component

/** Only one removal can be pending. */
class ComponentRemovalConfirmation {
    var pending: Component? = null
        private set

    private var openRequested = false

    fun request(component: Component) {
        pending = component
        openRequested = true
    }

    /** Returns `true` once after [request]: the caller opens the popup this frame. */
    fun consumeOpenRequest(): Boolean {
        val result = openRequested
        openRequested = false
        return result
    }

    /**
     * Call once per frame, after a possible open, with the object the inspector shows and whether the popup is open.
     */
    fun sync(inspected: GameObject?, popupOpen: Boolean) {
        val target = pending ?: return
        if (openRequested) return
        if (!popupOpen || !isAttached(target, inspected)) cancel()
    }

    /**
     * Confirm clicked: returns the component to remove, or `null` if it is no longer on [inspected]
     * (undo, selection change), and clears the state.
     */
    fun confirm(inspected: GameObject?): Component? {
        val target = pending
        cancel()
        return target?.takeIf { isAttached(it, inspected) }
    }

    fun cancel() {
        pending = null
        openRequested = false
    }

    // Identity check: GameObject.removeComponent does not clear Component.gameObject.
    private fun isAttached(component: Component, inspected: GameObject?): Boolean =
        inspected != null && inspected.components.any { it === component }
}
