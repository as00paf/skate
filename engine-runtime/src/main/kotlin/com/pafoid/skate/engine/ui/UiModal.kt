package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import org.joml.Vector4f

/** Size and spacing of a [UiModal.panel]; [dimAlpha] is the opacity of the full-screen dim behind it. */
data class UiModalStyle(
    val width: Float,
    val height: Float,
    val paddingX: Float,
    val paddingY: Float,
    val spacing: Float,
    val dimAlpha: Float = 0.6f,
)

/** A hidden modal canvas: a full-screen dim behind a centred panel that lays its children out vertically. */
object UiModal {
    fun panel(
        name: String,
        sortOrder: Int,
        panelName: String,
        style: UiModalStyle,
        content: GameObject.() -> Unit,
    ): GameObject = GameObject(name).apply {
        addComponent(UICanvasComponent(sortOrder = sortOrder, visible = false, modal = true))
        addComponent(UIElementComponent().stretched())
        addChild(GameObject("Dim").apply {
            addComponent(UIElementComponent().stretched())
            addComponent(UIImageComponent(tint = Vector4f(0f, 0f, 0f, style.dimAlpha)))
        })
        addChild(GameObject(panelName).apply {
            addComponent(
                UIElementComponent(
                    layout = UiLayoutGroup(
                        UiLayoutKind.VERTICAL,
                        paddingLeft = style.paddingX, paddingTop = style.paddingY,
                        paddingRight = style.paddingX, paddingBottom = style.paddingY,
                        spacing = style.spacing, fillCross = true,
                    )
                ).placed(0.5f, 0.5f, 0f, 0f, style.width, style.height)
            )
            addComponent(UIImageComponent(tint = Vector4f(0.1f, 0.1f, 0.14f, 0.95f)))
            content()
        })
    }
}
