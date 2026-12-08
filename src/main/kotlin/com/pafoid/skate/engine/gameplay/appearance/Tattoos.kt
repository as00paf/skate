package com.pafoid.skate.engine.gameplay.appearance

import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.serialization.Vector2fSerializer
import com.pafoid.skate.engine.gameplay.CharacterConfigs
import com.pafoid.skate.engine.render.material.CompositeLayer
import kotlinx.serialization.Serializable
import org.joml.Vector2f
import java.util.logging.Logger

/**
 * A tattoo (GPL-24 §6.4, human decision 4: applied live, baked once per change), stored as `*.tattoo.json`: an RGBA
 * [texture] with a transparent background, placed in the UV space of a body material's base colour texture. Its
 * square is scaled by [uvScale], turned by [rotationDeg] and its corner put at [uvOffset]; UVs are those of the model
 * file (u to the right, v down from the image's top). [targetMaterial] empty: the wearer's skin material.
 */
@Serializable
data class TattooDef(
    val id: String = "",
    /** Project-relative or `engine:` RGBA texture. */
    val texture: String = "",
    val targetMaterial: String = "",
    val uvOffset: @Serializable(with = Vector2fSerializer::class) Vector2f = Vector2f(),
    val uvScale: @Serializable(with = Vector2fSerializer::class) Vector2f = Vector2f(0.1f, 0.1f),
    val rotationDeg: Float = 0f,
    val opacity: Float = 1f,
)

/** Reading tattoo files and turning applied tattoos into composite layers (GPL-28, GPL-24g). Pure but for the reads. */
object Tattoos {
    const val EXTENSION = ".tattoo.json"
    private val logger = Logger.getLogger("Tattoos")

    /** The tattoo at [path], or null (logged) when it cannot be read; [read] is the engine's reader by default. */
    fun load(path: String, read: (String) -> String? = CharacterConfigs::readText): TattooDef? {
        val text = runCatching { read(path) }.getOrNull()
            ?: return null.also { logger.warning("Tattoo '$path' not found") }
        return runCatching { CharacterConfigs.json.decodeFromString(TattooDef.serializer(), text) }
            .onFailure { logger.warning("Tattoo '$path' is not valid: ${it.message}") }.getOrNull()
    }

    /** The material [tattoo] goes on: its own target, else the wearer's [skinMaterial]. */
    fun materialOf(tattoo: TattooDef, skinMaterial: String): String = tattoo.targetMaterial.ifBlank { skinMaterial }

    /**
     * The composite layers of [tattoos], in order (the later over the earlier), each with its texture from
     * [loadTexture]; a tattoo whose texture does not load or that is fully transparent is left out.
     */
    fun layers(tattoos: List<TattooDef>, loadTexture: (String) -> Texture?): List<CompositeLayer> = tattoos.mapNotNull { t ->
        if (t.opacity <= 0f || t.texture.isBlank()) return@mapNotNull null
        val texture = runCatching { loadTexture(t.texture) }.getOrNull() ?: return@mapNotNull null
        CompositeLayer(texture, Vector2f(t.uvOffset), Vector2f(t.uvScale), t.rotationDeg, t.opacity.coerceIn(0f, 1f))
    }
}
