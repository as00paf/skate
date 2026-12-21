package com.pafoid.skate.engine.gameplay.appearance

import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.serialization.Vector2fSerializer
import com.pafoid.skate.engine.assets.serialization.engineJson
import com.pafoid.skate.engine.gameplay.CharacterConfigs
import com.pafoid.skate.engine.render.material.CompositeLayer
import kotlinx.serialization.Serializable
import org.joml.Vector2f
import java.util.logging.Logger

/**
 * Placed in the UV space of a body material's base colour texture: the square is scaled by [uvScale], turned by
 * [rotationDeg] and its corner put at [uvOffset]; v runs down from the image's top. [targetMaterial] empty: the skin.
 */
@Serializable
data class TattooDef(
    val id: String = "",
    val texture: String = "",
    val targetMaterial: String = "",
    val uvOffset: @Serializable(with = Vector2fSerializer::class) Vector2f = Vector2f(),
    val uvScale: @Serializable(with = Vector2fSerializer::class) Vector2f = Vector2f(0.1f, 0.1f),
    val rotationDeg: Float = 0f,
    val opacity: Float = 1f,
)

object Tattoos {
    const val EXTENSION = ".tattoo.json"
    private val logger = Logger.getLogger("Tattoos")

    /** Null (logged) when it cannot be read. */
    fun load(path: String, read: (String) -> String? = CharacterConfigs::readText): TattooDef? {
        val text = runCatching { read(path) }.getOrNull()
            ?: return null.also { logger.warning("Tattoo '$path' not found") }
        return runCatching { engineJson.decodeFromString(TattooDef.serializer(), text) }
            .onFailure { logger.warning("Tattoo '$path' is not valid: ${it.message}") }.getOrNull()
    }

    fun materialOf(tattoo: TattooDef, skinMaterial: String): String = tattoo.targetMaterial.ifBlank { skinMaterial }

    /** Later layers go over earlier ones; a tattoo whose texture does not load or is fully transparent is left out. */
    fun layers(tattoos: List<TattooDef>, loadTexture: (String) -> Texture?): List<CompositeLayer> = tattoos.mapNotNull { t ->
        if (t.opacity <= 0f || t.texture.isBlank()) return@mapNotNull null
        val texture = runCatching { loadTexture(t.texture) }.getOrNull() ?: return@mapNotNull null
        CompositeLayer(texture, Vector2f(t.uvOffset), Vector2f(t.uvScale), t.rotationDeg, t.opacity.coerceIn(0f, 1f))
    }
}
