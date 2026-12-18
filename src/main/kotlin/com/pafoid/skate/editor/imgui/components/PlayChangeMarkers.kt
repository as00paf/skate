package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.engine.ecs.components.Component

/**
 * Marks the inspector rows of fields edited in Play. The editor sets [source]; while a component's inspector draws,
 * [isMarked] answers for its rows by field name (or script parameter name).
 */
object PlayChangeMarkers {
    var source: ((Component, String) -> Boolean)? = null

    private var current: Component? = null

    fun <T> within(component: Component, block: () -> T): T {
        val outer = current
        current = component
        try {
            return block()
        } finally {
            current = outer
        }
    }

    fun isMarked(name: String?): Boolean {
        val component = current ?: return false
        return name != null && source?.invoke(component, name) == true
    }
}
