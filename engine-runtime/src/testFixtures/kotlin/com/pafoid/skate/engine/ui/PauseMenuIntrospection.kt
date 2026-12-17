package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.getComponent

// Test fixture: reads a built pause menu back so editor Play, the exported game and the templates can be compared.

data class PauseMenuEntry(val name: String, val kind: Kind, val textKey: String, val height: Float) {
    enum class Kind { TEXT, BUTTON, SLIDER, OTHER }
}

/** Editor Play and the exported game must produce the same list for the same menu. */
fun PauseMenu.definition(menu: GameObject): List<PauseMenuEntry> {
    val panel = find(menu, PANEL) ?: return emptyList()
    return panel.children.map { go ->
        val height = go.getComponent<UIElementComponent>()?.height ?: 0f
        val button = go.getComponent<UIButtonComponent>()
        val text = go.getComponent<UITextComponent>()
        val slider = go.getComponent<UISliderComponent>()
        when {
            button != null -> PauseMenuEntry(go.name, PauseMenuEntry.Kind.BUTTON, button.labelKey, height)
            slider != null -> PauseMenuEntry(go.name, PauseMenuEntry.Kind.SLIDER, "", height)
            text != null -> PauseMenuEntry(go.name, PauseMenuEntry.Kind.TEXT, text.key, height)
            else -> PauseMenuEntry(go.name, PauseMenuEntry.Kind.OTHER, "", height)
        }
    }
}

/**
 * One line per object of [menu] in tree order with every drawn field, texts resolved through [strings] when
 * given. Two hosts show the same menu exactly when their snapshots are equal.
 */
fun PauseMenu.snapshot(menu: GameObject, strings: StringManager? = null): List<String> = buildList {
    fun text(key: String) = if (strings == null || key.isEmpty()) "" else " \"${strings.getString(key)}\""
    fun walk(go: GameObject, path: String) {
        val parts = mutableListOf(path)
        go.getComponent<UICanvasComponent>()?.let {
            parts += "canvas(sort=${it.sortOrder} ${it.scaleMode} ${it.referenceWidth}x${it.referenceHeight} match=${it.match} visible=${it.visible} modal=${it.modal})"
        }
        go.getComponent<UIElementComponent>()?.let {
            parts += "element(anchors=${it.anchorMinX},${it.anchorMinY},${it.anchorMaxX},${it.anchorMaxY} pivot=${it.pivotX},${it.pivotY} " +
                "pos=${it.x},${it.y} size=${it.width}x${it.height} layout=${it.layout} visible=${it.visible} " +
                "interactable=${it.interactable} opacity=${it.opacity} z=${it.zOrder} rect=${it.rect.x},${it.rect.y},${it.rect.w},${it.rect.h})"
        }
        go.getComponent<UIImageComponent>()?.let {
            parts += "image(texture=${it.texturePath} tint=${it.tint} slices=${it.sliceLeft},${it.sliceTop},${it.sliceRight},${it.sliceBottom})"
        }
        go.getComponent<UITextComponent>()?.let {
            parts += "text(key=${it.key}${text(it.key)} args=${it.args} color=${it.color} size=${it.fontSize} align=${it.alignX},${it.alignY} quantity=${it.quantity})"
        }
        go.getComponent<UIButtonComponent>()?.let {
            parts += "button(label=${it.labelKey}${text(it.labelKey)} colors=${it.normalColor} ${it.hoverColor} ${it.pressedColor} " +
                "${it.disabledColor} ${it.focusColor} ${it.labelColor} size=${it.fontSize} clickable=${it.onClick != null})"
        }
        go.getComponent<UISliderComponent>()?.let {
            parts += "slider(range=${it.min}..${it.max} value=${it.value} step=${it.step} track=${it.trackColor} fill=${it.fillColor} " +
                "listens=${it.onValueChanged != null})"
        }
        add(parts.joinToString(" "))
        go.children.forEach { walk(it, "$path/${it.name}") }
    }
    walk(menu, menu.name)
}
