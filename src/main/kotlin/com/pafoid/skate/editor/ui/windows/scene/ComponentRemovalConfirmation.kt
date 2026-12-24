package com.pafoid.skate.editor.ui.windows.scene

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Component

class ComponentRemovalConfirmation {
    var pending: Component? = null
        private set

    private var openRequested = false

    fun request(component: Component) {
        pending = component
        openRequested = true
    }

    fun consumeOpenRequest(): Boolean {
        val result = openRequested
        openRequested = false
        return result
    }

    fun sync(inspected: GameObject?, popupOpen: Boolean) {
        val target = pending ?: return
        if (openRequested) return
        if (!popupOpen || !isAttached(target, inspected)) cancel()
    }

    fun confirm(inspected: GameObject?): Component? {
        val target = pending
        cancel()
        return target?.takeIf { isAttached(it, inspected) }
    }

    fun cancel() {
        pending = null
        openRequested = false
    }

    private fun isAttached(component: Component, inspected: GameObject?): Boolean =
        inspected != null && inspected.components.any { it === component }
}
