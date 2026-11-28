package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.events.ComponentFieldAction
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.engine.assets.data.Sprite
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.SpriteRenderer
import org.joml.Vector2f

private const val KEY = "component.SpriteRenderer"
private val SPRITE = SpriteRenderer::class.java.getDeclaredField("sprite").apply { isAccessible = true }

fun SpriteRenderer.imgui(engine: Engine) {
    if (MImGui.colorPicker4(engine.stringManager.getString("$KEY.color"), color)) {
        color.set(color[0], color[1], color[2], color[3])//TODO: use event system
    }
    zIndex = MImGui.dragInt(engine.stringManager.getString("$KEY.zIndex"), zIndex)
    // The sprite's texture (REN-50): a Textures asset picker; a change replaces the sprite in one undoable command
    textureRefRow(engine, "sprite.${System.identityHashCode(this)}", "$KEY.sprite", sprite.texture, engine.assetsManager::getTexture) { texture ->
        engine.eventSystem.publish(ComponentFieldAction.Set(this, SPRITE, sprite.withTexture(texture)))
    }
}

/** A copy of this sprite drawing [texture], with the same texture coordinates and size. */
internal fun Sprite.withTexture(texture: Texture?): Sprite =
    Sprite(texture, Array(texCoords.size) { Vector2f(texCoords[it]) }).also {
        it.width = width
        it.height = height
    }
