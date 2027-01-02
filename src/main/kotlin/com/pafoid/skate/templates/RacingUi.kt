package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIImageComponent
import com.pafoid.skate.engine.ui.UITextComponent
import org.joml.Vector4f

private const val LINE = 1.4f
private const val TEXT_WIDTH = 1600f

internal val RACING_YELLOW = Vector4f(1f, 0.85f, 0.1f, 1f)
internal val RACING_PALE = Vector4f(0.85f, 0.95f, 1f, 1f)

internal class RacingLabel(
    val key: String,
    val size: Float,
    val args: List<String> = emptyList(),
    val color: Vector4f = Vector4f(1f),
)

internal fun racingElement(anchorX: Float, x: Float, y: Float, width: Float, height: Float) =
    UIElementComponent().placed(anchorX, 0f, x, y, width, height)

internal fun UIElementComponent.hidden() = also { it.visible = false }

internal fun racingText(name: String, label: RacingLabel, anchorX: Float, x: Float, y: Float) = GameObject(name)
    .addComponent(racingElement(anchorX, x, y, TEXT_WIDTH, label.size * LINE))
    .addComponent(UITextComponent(label.key, label.args, Vector4f(label.color), label.size, alignX = anchorX))

internal fun racingPanel(name: String, element: UIElementComponent) = GameObject(name).addComponent(element)
    .addComponent(UIImageComponent(tint = Vector4f(0.03f, 0.06f, 0.14f, 0.66f)))
