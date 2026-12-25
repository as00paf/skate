package com.pafoid.skate.editor.ui.actions

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIImageComponent
import com.pafoid.skate.engine.ui.UIListComponent
import com.pafoid.skate.engine.ui.UIMapComponent
import com.pafoid.skate.engine.ui.UIMapMarkerComponent
import com.pafoid.skate.engine.ui.UIProgressBarComponent
import com.pafoid.skate.engine.ui.UISliderComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.engine.ui.UITextInputComponent
import com.pafoid.skate.engine.ui.UiFactory
import com.pafoid.skate.engine.ui.UiKind
import com.pafoid.skate.engine.ui.UiLayoutKind
import org.joml.Vector4f

object UiParents {
    private val contents = setOf(
        UITextComponent::class, UIButtonComponent::class, UISliderComponent::class, UIProgressBarComponent::class,
        UIListComponent::class, UITextInputComponent::class, UIMapComponent::class, UIMapMarkerComponent::class,
    )
    private val untinted = Vector4f(1f)

    fun forNew(kind: UiKind, selected: GameObject?): GameObject? =
        if (selected == null || kind == UiKind.MAP_MARKER || isContainer(selected)) selected else selected.parent

    private fun isContainer(gameObject: GameObject): Boolean {
        val layout = gameObject.getComponent<UIElementComponent>()?.layout?.kind ?: UiLayoutKind.NONE
        val isCanvas = gameObject.getComponent<UICanvasComponent>() != null
        return isCanvas || layout != UiLayoutKind.NONE || isPanel(gameObject)
    }

    private fun isPanel(gameObject: GameObject): Boolean {
        val image = gameObject.getComponent<UIImageComponent>()
        val picture = image != null && (image.texturePath != null || image.tint == untinted)
        return UiFactory.isUi(gameObject) && gameObject.components.none { it::class in contents } &&
            (!picture || gameObject.children.any(UiFactory::isUi))
    }
}
