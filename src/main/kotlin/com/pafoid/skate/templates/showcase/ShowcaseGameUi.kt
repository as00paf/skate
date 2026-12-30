package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIImageComponent
import com.pafoid.skate.engine.ui.UIListComponent
import com.pafoid.skate.engine.ui.UIProgressBarComponent
import com.pafoid.skate.engine.ui.UISliderComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.engine.ui.UITextInputComponent
import com.pafoid.skate.engine.ui.UiFactory
import com.pafoid.skate.engine.ui.UiListItem
import com.pafoid.skate.engine.ui.UiScreenMatch
import org.joml.Vector3f
import org.joml.Vector4f

object ShowcaseGameUi {

    const val AREA = "gameui"
    const val LABEL = "Game UI"
    const val SCRIPT = "ShowcaseGameUi.lua"

    const val STATION = "[Game UI] Station"
    const val CANVAS = "[Game UI] Panel canvas"
    const val PANEL = "WidgetPanel"
    const val CLOSE = "GameUiClose"

    val STRING_KEYS = listOf("title", "close").map { "showcase.gameui.$it" } +
        listOf("showcase.text", "showcase.button", "showcase.font", "showcase.text_edge", "showcase.list.row")

    private const val WIDTH = 480f
    private const val HEIGHT = 604f
    private const val PADDING = 40f
    private const val INNER_WIDTH = WIDTH - 2 * PADDING
    private const val HALF_WIDTH = INNER_WIDTH / 2f
    private const val EDGE_HEIGHT = 48f
    private const val CLOSE_WIDTH = 120f

    private const val SCREEN_Y = 1.5f
    private const val SCREEN_Z = -0.6f
    private const val SCREEN_FRONT = SCREEN_Z + 0.08f

    private val DARK = Vector4f(0.08f, 0.14f, 0.26f, 1f)
    private val GREY = Vector4f(0.5f, 0.5f, 0.55f, 1f)
    private val BLUE = Vector4f(0.25f, 0.5f, 0.9f, 1f)
    private val GREEN = Vector4f(0.3f, 0.8f, 0.45f, 1f)
    private val YELLOW = Vector4f(1f, 0.8f, 0.2f, 1f)

    fun station(center: Vector3f, assets: String): List<GameObject> {
        fun at(x: Float, y: Float, z: Float) = Vector3f(center).add(x, y, z)
        val station = GameObject(STATION).addComponent(Transform(Vector3f(center)))
        if (assets.isNotBlank()) station.addComponent(ScriptComponent(assets + "Scripts/" + SCRIPT))
        return listOf(
            station,
            box("Post", at(0f, 0.4f, SCREEN_Z), Vector3f(0.1f, 0.4f, 0.05f), GREY),
            box("Screen", at(0f, SCREEN_Y, SCREEN_Z), Vector3f(1.3f, 0.8f, 0.06f), DARK),
            box("Screen title", at(-0.4f, SCREEN_Y + 0.55f, SCREEN_FRONT), Vector3f(0.7f, 0.08f, 0.02f), YELLOW),
            box("Screen row 1", at(0f, SCREEN_Y + 0.25f, SCREEN_FRONT), Vector3f(1.1f, 0.08f, 0.02f), BLUE),
            box("Screen row 2", at(0f, SCREEN_Y, SCREEN_FRONT), Vector3f(1.1f, 0.08f, 0.02f), GREY),
            box("Screen button", at(0f, SCREEN_Y - 0.45f, SCREEN_FRONT), Vector3f(0.5f, 0.16f, 0.02f), GREEN),
        )
    }

    private fun box(name: String, pos: Vector3f, half: Vector3f, color: Vector4f) = GameObject("[$LABEL] $name")
        .addComponent(Transform(pos, half))
        .addComponent(RenderComponent(`3dModel`(EngineDefaults.Models.CUBE), Material(baseColor = Vector4f(color))))

    fun panel(): GameObject {
        val canvas = GameObject(CANVAS).addComponent(
            UICanvasComponent(sortOrder = 40, visible = false).apply {
                screenMatch = UiScreenMatch.EXPAND
                hiddenByModal = true
            },
        )
        val panel = GameObject(PANEL)
            .addComponent(UIElementComponent().placed(1f, 1f, -20f, -20f, WIDTH, HEIGHT))
            .addComponent(UIImageComponent(tint = Vector4f(0.1f, 0.2f, 0.4f, 0.8f)))
        val title = UITextComponent("showcase.gameui.title", fontSize = 32f)
        panel.addChild(node("GameUiTitle", 16f, 48f).addComponent(title))
        panel.addChild(
            node(CLOSE, 16f, 48f, CLOSE_WIDTH, PADDING + INNER_WIDTH - CLOSE_WIDTH)
                .addComponent(UIButtonComponent("showcase.gameui.close", fontSize = 24f)),
        )
        panel.addChild(
            node("TextInput", 84f, 50f)
                .addComponent(UITextInputComponent(placeholderKey = UiFactory.DEFAULT_TEXT_INPUT_KEY, fontSize = 28f)),
        )
        val rows = List(3) { UiListItem("showcase.list.row", listOf("${it + 1}")) }
        panel.addChild(node("List", 152f, 108f).addComponent(UIListComponent(rows, itemHeight = 36f)))
        panel.addChild(
            node("FontSample", 278f, 40f).addComponent(
                UITextComponent(
                    "showcase.font", color = Vector4f(0.7f, 1f, 0.8f, 1f), fontSize = 26f,
                    fontPath = EngineDefaults.Fonts.VICTOR_MONO,
                ),
            ),
        )
        panel.addChild(
            node("FormattedText", 326f, 44f)
                .addComponent(UITextComponent("showcase.text", listOf("42"), Vector4f(1f, 0.8f, 0.2f, 1f), 32f)),
        )
        panel.addChild(outlinedText())
        panel.addChild(node("Button", 446f, 56f, 300f, 90f).addComponent(UIButtonComponent("showcase.button")))
        panel.addChild(node("Progress", 516f, 30f).addComponent(UIProgressBarComponent(value = 0.6f)))
        panel.addChild(node("Slider", 558f, 30f).addComponent(UISliderComponent(0f, 1f, 0.3f)))
        return canvas.apply { addChild(panel) }
    }

    private fun outlinedText(): GameObject {
        val text = UITextComponent("showcase.text_edge", fontSize = 40f, alignX = 0.5f)
        text.outlineColor.set(0.05f, 0.2f, 0.75f, 1f)
        text.outlineWidth = 3f
        text.shadowX = 4f
        text.shadowY = 4f
        return node("OutlinedText", 384f, EDGE_HEIGHT).apply {
            addChild(half("OnWhite", 0f, 1f))
            addChild(half("OnBlack", HALF_WIDTH, 0f))
            addChild(node("OutlinedLabel", 0f, EDGE_HEIGHT, INNER_WIDTH, 0f).addComponent(text))
        }
    }

    private fun half(name: String, x: Float, shade: Float) = node(name, 0f, EDGE_HEIGHT, HALF_WIDTH, x)
        .addComponent(UIImageComponent(tint = Vector4f(shade, shade, shade, 1f)))

    private fun node(name: String, y: Float, height: Float, width: Float = INNER_WIDTH, x: Float = PADDING) =
        GameObject(name).addComponent(UIElementComponent().placed(0f, 0f, x, y, width, height))
}
