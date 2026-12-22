package com.pafoid.skate.engine.render.text

import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.renderer.RenderTraversal
import com.pafoid.skate.engine.render.ui.SdfFontData
import com.pafoid.skate.engine.render.ui.UiFonts
import com.pafoid.skate.engine.ui.UiTextArgs

/** Records every visible [WorldTextComponent] into the [WorldTextList] returned by [list], once per frame. */
class WorldTextSystem(
    private val list: () -> WorldTextList?,
    private val strings: StringManager,
    private val fonts: UiFonts,
) : System() {
    override val runsInEditMode: Boolean get() = true

    override val phase = SystemPhase.RENDER

    private val texts = query(WorldTextComponent::class, Transform::class)

    override fun render(alpha: Float) {
        val list = list() ?: return
        list.clear()
        texts.forEach { record(list, it) }
    }

    private fun record(list: WorldTextList, go: GameObject) {
        val text = go.getComponent<WorldTextComponent>()?.takeIf(::hasInk) ?: return
        val transform = go.getComponent<Transform>()?.takeIf { it.enabled && isShown(go) } ?: return
        val label = labelOf(go, text)
        if (label.block.glyphCount > 0) {
            label.place(transform.worldMatrix, text.facing, text.size)
            label.color.set(text.color)
            label.outline = text.outline.coerceIn(0f, 1f)
            list.add(label)
        }
    }

    private fun hasInk(text: WorldTextComponent): Boolean = text.enabled && text.size > 0f && text.color.w > 0f

    private fun labelOf(go: GameObject, text: WorldTextComponent): WorldTextLabel {
        val font = fonts.dataFor(text.fontPath)
        val cache = text.cache?.takeIf { it.label.entity === go }
            ?: WorldTextCache(WorldTextLabel(go, font, WorldTextBlock.EMPTY)).also { text.cache = it }
        return cache.update(text, font, strings)
    }

    private fun isShown(go: GameObject): Boolean {
        var node: GameObject? = go
        while (node != null && node !is Scene) {
            if (!RenderTraversal.isRendered(node)) return false
            node = node.parent
        }
        return true
    }
}

/** Resolves and lays out a text again only when something it depends on changed. */
internal class WorldTextCache(val label: WorldTextLabel) {
    private var key = ""
    private var args: List<String> = emptyList()
    private var keyText = ""
    private var revision = -1
    private var resolved = ""
    private var alignX = Float.NaN
    private var alignY = Float.NaN

    fun update(text: WorldTextComponent, font: SdfFontData, strings: StringManager): WorldTextLabel {
        val latest = if (text.key.isEmpty()) text.text else lookUp(text, strings)
        val aligned = text.alignX == alignX && text.alignY == alignY
        if (!aligned || font !== label.font || latest != resolved) {
            resolved = latest
            alignX = text.alignX
            alignY = text.alignY
            label.font = font
            label.block = WorldTextLayout.layout(font, latest, alignX, alignY)
        }
        return label
    }

    private fun lookUp(text: WorldTextComponent, strings: StringManager): String {
        val latest = strings.revision
        if (latest != revision || text.key != key || !sameArgs(text.args)) {
            revision = latest
            key = text.key
            args = text.args.toList()
            keyText = UiTextArgs.text(strings, key, args)
        }
        return keyText
    }

    private fun sameArgs(other: List<String>): Boolean {
        var same = other.size == args.size
        var i = 0
        while (same && i < other.size) {
            same = other[i] == args[i]
            i++
        }
        return same
    }
}
