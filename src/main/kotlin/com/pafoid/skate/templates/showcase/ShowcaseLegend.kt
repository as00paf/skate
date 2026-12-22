package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIImageComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.engine.ui.UiLayoutGroup
import com.pafoid.skate.engine.ui.UiLayoutKind
import org.joml.Vector4f

object ShowcaseLegend {

    const val PANEL = "LegendPanel"
    const val TITLE = "LegendTitle"
    const val ROW = 28f
    const val GAP = 4f

    val OPEN_ZONE = ShowcaseLayout.RENDERING

    val STRING_KEYS = listOf("showcase.legend.open", "showcase.legend.closed", "showcase.legend.view") +
        ShowcaseLayout.ZONES.map { zoneKey(it) }

    private const val X = 20f
    private const val Y = 140f
    private const val WIDTH = 560f
    private const val PADDING = 10f
    private const val PADDING_Y = 8f
    private const val TITLE_HEIGHT = 36f
    private const val TITLE_FONT = 32f
    private const val FONT = 20f
    private const val INNER_WIDTH = WIDTH - 2 * PADDING
    private const val VIEW_WIDTH = 140f
    private const val INDENT = 20f
    private const val HEADER_SHADE = 0.75f

    fun zoneKey(zone: ShowcaseLayout.Zone) = "showcase.zone.${zone.key}"

    fun sectionName(zone: ShowcaseLayout.Zone) = "LegendZone_${zone.key}"

    fun headerName(zone: ShowcaseLayout.Zone) = "LegendHeader_${zone.key}"

    fun areasName(zone: ShowcaseLayout.Zone) = "LegendAreas_${zone.key}"

    private fun listHeight(rows: Int) = rows * (ROW + GAP) - GAP

    private fun sectionHeight(zone: ShowcaseLayout.Zone) =
        if (zone === OPEN_ZONE) ROW + GAP + listHeight(ShowcaseLayout.placements(zone).size) else ROW

    fun build(): GameObject {
        val sections = ShowcaseLayout.ZONES
        val rows = listOf(TITLE_HEIGHT, ROW) + sections.map(::sectionHeight)
        val height = 2 * PADDING_Y + rows.sum() + GAP * (rows.size - 1)
        val element = UIElementComponent().placed(0f, 0f, X, Y, WIDTH, height)
        element.layout = UiLayoutGroup(
            UiLayoutKind.VERTICAL, PADDING, PADDING_Y, PADDING, PADDING_Y, spacing = GAP, fillCross = true,
        )
        val panel = GameObject(PANEL)
            .addComponent(element)
            .addComponent(UIImageComponent(tint = Vector4f(0.05f, 0.08f, 0.15f, 0.75f)))
        panel.addChild(
            node(TITLE, 0f, 0f, INNER_WIDTH, TITLE_HEIGHT)
                .addComponent(UITextComponent("showcase.areas", fontSize = TITLE_FONT)),
        )
        panel.addChild(focusButton(FeatureShowcase.OVERVIEW, "showcase.overview", 0f, 0f, INNER_WIDTH))
        sections.forEach { panel.addChild(section(it)) }
        return panel
    }

    private fun section(zone: ShowcaseLayout.Zone): GameObject {
        val areas = ShowcaseLayout.placements(zone)
        val open = zone === OPEN_ZONE
        val color = Vector4f(zone.color).mul(HEADER_SHADE, HEADER_SHADE, HEADER_SHADE, 1f)
        val label = if (open) "showcase.legend.open" else "showcase.legend.closed"
        val section = node(sectionName(zone), 0f, 0f, INNER_WIDTH, sectionHeight(zone))
        val header = UIButtonComponent(label, normalColor = color, fontSize = FONT)
        header.labelArgs = listOf("@${zoneKey(zone)}", "${areas.size}")
        section.addChild(
            node(headerName(zone), 0f, 0f, INNER_WIDTH - VIEW_WIDTH - GAP, ROW).addComponent(header),
        )
        val view = FeatureShowcase.zoneFocusKey(zone)
        section.addChild(focusButton(view, "showcase.legend.view", INNER_WIDTH - VIEW_WIDTH, 0f, VIEW_WIDTH))
        val list = node(areasName(zone), INDENT, ROW + GAP, INNER_WIDTH - INDENT, listHeight(areas.size))
        list.getComponent<UIElementComponent>()?.visible = open
        areas.forEachIndexed { i, p ->
            val y = i * (ROW + GAP)
            list.addChild(focusButton(p.area, "showcase.area.${p.area}", 0f, y, INNER_WIDTH - INDENT))
        }
        section.addChild(list)
        return section
    }

    private fun focusButton(key: String, label: String, x: Float, y: Float, width: Float) =
        node(FeatureShowcase.focusButtonName(key), x, y, width, ROW)
            .addComponent(UIButtonComponent(label, fontSize = FONT))

    private fun node(name: String, x: Float, y: Float, width: Float, height: Float) =
        GameObject(name).addComponent(UIElementComponent().placed(0f, 0f, x, y, width, height))
}
