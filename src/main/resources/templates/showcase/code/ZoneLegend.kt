package showcase

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UIElementComponent

object ZoneLegend {
    const val HEADER = "LegendHeader_"
    const val AREAS = "LegendAreas_"
    const val OPEN = "showcase.legend.open"
    const val CLOSED = "showcase.legend.closed"

    fun toggle(button: GameObject) {
        if (!button.name.startsWith(HEADER)) return
        val section = button.parent ?: return
        val panel = section.parent ?: return
        val opening = areasOf(section)?.visible == false
        val grown = panel.children.sumOf { resize(it, opening && it === section).toDouble() }
        panel.getComponent<UIElementComponent>()?.let { it.height += grown.toFloat() }
    }

    private fun resize(section: GameObject, open: Boolean): Float {
        val areas = areasOf(section) ?: return 0f
        val box = section.getComponent<UIElementComponent>() ?: return 0f
        val header = section.children.first { it.name.startsWith(HEADER) }
        val headerHeight = header.getComponent<UIElementComponent>()?.height ?: return 0f
        val before = box.height
        areas.visible = open
        box.height = if (open) areas.y + areas.height else headerHeight
        header.getComponent<UIButtonComponent>()?.labelKey = if (open) OPEN else CLOSED
        return box.height - before
    }

    private fun areasOf(section: GameObject): UIElementComponent? =
        section.children.firstOrNull { it.name.startsWith(AREAS) }?.getComponent<UIElementComponent>()
}
