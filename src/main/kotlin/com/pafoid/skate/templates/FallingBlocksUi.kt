package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIImageComponent
import com.pafoid.skate.engine.ui.UITextComponent
import org.joml.Vector4f

internal val BLOCKS_CYAN = Vector4f(0.10f, 0.90f, 1.00f, 1f)
internal val BLOCKS_MAGENTA = Vector4f(1.00f, 0.25f, 0.75f, 1f)
internal val BLOCKS_YELLOW = Vector4f(1.00f, 0.88f, 0.10f, 1f)
internal val BLOCKS_WHITE = Vector4f(1f)
internal val BLOCKS_MUTED = Vector4f(0.62f, 0.68f, 0.86f, 1f)

private const val LINE = 1.4f

internal class Label(
    val key: String,
    val size: Float,
    val color: Vector4f = BLOCKS_WHITE,
    val args: List<String> = emptyList(),
    val visible: Boolean = true,
    val anchorX: Float = 0.5f,
)

internal object FallingBlocksUi {
    private val PANEL = Vector4f(0.04f, 0.05f, 0.13f, 0.86f)
    private val PAD = Vector4f(0.08f, 0.1f, 0.24f, 0.7f)

    fun canvas(name: String, safeArea: Boolean = false, visible: Boolean = true, menu: Boolean = false) =
        GameObject(name).addComponent(
            UICanvasComponent(match = 1f, visible = visible, modal = menu).also { it.useSafeArea = safeArea },
        )

    fun text(name: String, label: Label, x: Float, y: Float, width: Float = 600f): GameObject {
        val element = UIElementComponent(visible = label.visible)
            .placed(label.anchorX, 0f, x, y, width, label.size * LINE)
        val text = UITextComponent(label.key, label.args, Vector4f(label.color), label.size, alignX = label.anchorX)
        return GameObject(name).addComponent(element).addComponent(text)
    }

    fun left(name: String, label: Label, x: Float, y: Float) =
        text(name, Label(label.key, label.size, label.color, label.args, label.visible, 0f), x, y, 700f)

    fun centred(name: String, label: Label, y: Float) = text(name, label, 0f, y, 560f)

    fun panel(name: String, place: UIElementComponent, accent: Vector4f) = GameObject(name)
        .addComponent(place)
        .addComponent(UIImageComponent(tint = Vector4f(PANEL)))
        .also {
            val top = UIElementComponent().placed(0.5f, 0f, 0f, 0f, place.width, 6f)
            it.addChild(bar("${name}Accent", top, accent))
        }

    fun bar(name: String, place: UIElementComponent, color: Vector4f) = GameObject(name)
        .addComponent(place)
        .addComponent(UIImageComponent(tint = Vector4f(color)))

    fun button(name: String, key: String, y: Float, args: List<String> = emptyList(), focus: Boolean = false) =
        GameObject(name)
            .addComponent(UIElementComponent().placed(0f, 0f, 140f, y, 560f, 88f).also { it.initialFocus = focus })
            .addComponent(styled(UIButtonComponent(key, fontSize = 42f)).also { it.labelArgs = args })

    fun centredButton(name: String, key: String, y: Float, x: Float, focus: Boolean = false) = GameObject(name)
        .addComponent(UIElementComponent().placed(0.5f, 0f, x, y, 360f, 88f).also { it.initialFocus = focus })
        .addComponent(styled(UIButtonComponent(key, fontSize = 40f)))

    fun padButton(name: String, key: String, place: UIElementComponent) = GameObject(name)
        .addComponent(place)
        .addComponent(styled(UIButtonComponent(key, fontSize = 34f)).also { it.normalColor = Vector4f(PAD) })

    private fun styled(button: UIButtonComponent) = button.apply {
        normalColor = Vector4f(0.07f, 0.08f, 0.2f, 0.9f)
        hoverColor = Vector4f(0.16f, 0.36f, 0.62f, 0.95f)
        pressedColor = Vector4f(0.5f, 0.12f, 0.4f, 1f)
        focusColor = Vector4f(BLOCKS_YELLOW)
        labelColor = Vector4f(BLOCKS_WHITE)
    }
}
