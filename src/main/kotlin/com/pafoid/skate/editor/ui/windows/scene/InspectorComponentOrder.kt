package com.pafoid.skate.editor.ui.windows.scene

import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.Transform

object InspectorComponentOrder {
    fun sorted(components: List<Component>, title: (Component) -> String): List<Component> =
        components.sortedWith(
            compareBy<Component> { it !is Transform }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { title(it) },
        )
}
