package com.pafoid.skate.engine.assets.surface

import com.pafoid.skate.engine.terrain.surface.SurfaceDeform
import com.pafoid.skate.engine.terrain.surface.SurfaceType
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * A project surface (`.sksurface`, AST-57, REN-44 §3.1 / Q4): adds a surface, or overrides a built-in one with the same
 * [id]. Every field left out comes from [base]: the named built-in, else the built-in with the same [id], else
 * concrete. So a file holding only `"id": "sand", "friction": 0.4` makes sand grippier and keeps the rest.
 */
@Serializable
data class SurfaceAsset(
    /** Format version; readers reject a newer one. */
    val version: Int = VERSION,
    /** Stable id stored in terrain layers and `.skmat` files: lowercase letters, digits and `_`. */
    val id: String = "",
    /** Built-in surface the unset fields come from; empty: the built-in with the same [id], else concrete. */
    val base: String = "",
    val friction: Float? = null,
    val rollingResistance: Float? = null,
    val sinkDepth: Float? = null,
    val skateGrip: Float? = null,
    val pushable: Boolean? = null,
    val deform: SurfaceDeform? = null,
    /** Game seconds for a trail to fade; a negative value keeps trails until reset. */
    val trailRecoverySeconds: Float? = null,
    val audio: String? = null,
    val particles: String? = null,
    val wetness: Float? = null,
    val sparkle: Float? = null,
    /** Debug-view colour, `#RRGGBB`. */
    val debugColor: String? = null,
) {
    /** The surface this asset defines; throws [IllegalArgumentException] for a bad id, base, value or colour. */
    fun toSurface(): SurfaceType {
        require(ID.matches(id)) { "Surface id \"$id\" must be lowercase letters, digits and _" }
        val from = if (base.isNotEmpty()) requireNotNull(SurfaceTypes.builtIn(base)) { "Unknown base surface \"$base\"" }
        else SurfaceTypes.builtIn(id) ?: SurfaceTypes.CONCRETE
        fun Float?.checked(name: String, max: Float = Float.MAX_VALUE): Float? = this?.also {
            require(it.isFinite() && it >= 0f && it <= max) { "$name must be between 0 and $max, was $it" }
        }
        return from.copy(
            id = id,
            friction = friction.checked("friction") ?: from.friction,
            rollingResistance = rollingResistance.checked("rollingResistance", 1f) ?: from.rollingResistance,
            sinkDepth = sinkDepth.checked("sinkDepth") ?: from.sinkDepth,
            skateGrip = skateGrip.checked("skateGrip") ?: from.skateGrip,
            pushable = pushable ?: from.pushable,
            deform = deform ?: from.deform,
            trailRecoverySeconds = trailRecoverySeconds?.let { if (it < 0f) SurfaceType.NEVER else it } ?: from.trailRecoverySeconds,
            // A new id has no sound set of its own: it sounds like its base until it names one.
            audio = audio ?: from.audio,
            particles = particles ?: from.particles,
            wetness = wetness.checked("wetness", 1f) ?: from.wetness,
            sparkle = sparkle.checked("sparkle", 1f) ?: from.sparkle,
            debugColor = debugColor?.let(::parseColor) ?: from.debugColor,
        )
    }

    companion object {
        const val VERSION = 1
        const val EXTENSION = "sksurface"

        private val ID = Regex("[a-z0-9_]+")
        private val COLOR = Regex("#?([0-9a-fA-F]{6})")

        private val json = Json {
            prettyPrint = true
            ignoreUnknownKeys = true
            explicitNulls = false
        }

        fun encode(asset: SurfaceAsset): String = json.encodeToString(serializer(), asset)

        /** The asset in [text]; throws [IllegalArgumentException] for a newer version or a malformed file. */
        fun decode(text: String): SurfaceAsset {
            val asset = try {
                json.decodeFromString(serializer(), text)
            } catch (e: SerializationException) {
                throw IllegalArgumentException("Malformed .$EXTENSION: ${e.message}", e)
            }
            require(asset.version <= VERSION) { "This .$EXTENSION is version ${asset.version}; this engine reads up to $VERSION" }
            return asset
        }

        private fun parseColor(text: String): Int =
            requireNotNull(COLOR.matchEntire(text.trim())) { "debugColor must be #RRGGBB, was \"$text\"" }.groupValues[1].toInt(16)
    }
}
