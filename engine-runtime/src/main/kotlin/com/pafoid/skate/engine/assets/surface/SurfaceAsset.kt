package com.pafoid.skate.engine.assets.surface

import com.pafoid.skate.engine.audio.OverlaySurfaces
import com.pafoid.skate.engine.audio.SurfaceSoundKind
import com.pafoid.skate.engine.terrain.surface.SurfaceDeform
import com.pafoid.skate.engine.terrain.surface.SurfaceType
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Every field left out comes from [base], so `"id": "sand", "friction": 0.4` makes sand grippier and keeps the rest. */
@Serializable
data class SurfaceAsset(
    val version: Int = VERSION,
    /** Stored in terrain layers and `.skmat` files: lowercase letters, digits and `_`. */
    val id: String = "",
    /** Empty: the built-in with the same [id], else concrete. */
    val base: String = "",
    val friction: Float? = null,
    val rollingResistance: Float? = null,
    val sinkDepth: Float? = null,
    val skateGrip: Float? = null,
    val pushable: Boolean? = null,
    val deform: SurfaceDeform? = null,
    /** Negative keeps trails until reset. */
    val trailRecoverySeconds: Float? = null,
    val audio: String? = null,
    val particles: String? = null,
    val wetness: Float? = null,
    val sparkle: Float? = null,
    val debugColor: String? = null,
    /**
     * Clips by [SurfaceSoundKind.suffix]: project paths or `engine:` references. One is picked each time; a loop plays
     * the first. An empty list is silent, a kind left out keeps the sounds of [audio].
     */
    val sounds: Map<String, List<String>>? = null,
) {
    /** Throws [IllegalArgumentException] for a bad id, base, value, colour or sound kind. */
    fun toSurface(): SurfaceType {
        require(ID.matches(id)) { "Surface id \"$id\" must be lowercase letters, digits and _" }
        val from = if (base.isNotEmpty()) {
            requireNotNull(engineSurface(base)) { "Unknown base surface \"$base\"" }
        } else {
            engineSurface(id) ?: SurfaceTypes.CONCRETE
        }
        val unknown = sounds.orEmpty().keys - SOUND_KINDS
        require(unknown.isEmpty()) { "Unknown sounds $unknown: use ${SOUND_KINDS.joinToString()}" }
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
            audio = audio ?: from.audio,
            particles = particles ?: from.particles,
            wetness = wetness.checked("wetness", 1f) ?: from.wetness,
            sparkle = sparkle.checked("sparkle", 1f) ?: from.sparkle,
            debugColor = debugColor?.let(::parseColor) ?: from.debugColor,
            sounds = sounds ?: from.sounds,
        )
    }

    companion object {
        const val VERSION = 1
        const val EXTENSION = "sksurface"

        /** Under `Assets/Data`, where the editor puts new ones; a file anywhere under `Assets` is read. */
        const val FOLDER = "Surfaces"

        private val SOUND_KINDS = SurfaceSoundKind.entries.map { it.suffix }

        private val ID = Regex("[a-z0-9_]+")
        private val COLOR = Regex("#?([0-9a-fA-F]{6})")

        private val json = Json {
            prettyPrint = true
            ignoreUnknownKeys = true
            explicitNulls = false
        }

        fun encode(asset: SurfaceAsset): String = json.encodeToString(serializer(), asset)

        /** Throws [IllegalArgumentException] for a newer version or a malformed file. */
        fun decode(text: String): SurfaceAsset {
            val asset = try {
                json.decodeFromString(serializer(), text)
            } catch (e: SerializationException) {
                throw IllegalArgumentException("Malformed .$EXTENSION: ${e.message}", e)
            }
            require(asset.version <= VERSION) { "This .$EXTENSION is version ${asset.version}; this engine reads up to $VERSION" }
            return asset
        }

        private fun engineSurface(id: String): SurfaceType? = SurfaceTypes.builtIn(id) ?: OverlaySurfaces.find(id)

        private fun parseColor(text: String): Int =
            requireNotNull(COLOR.matchEntire(text.trim())) { "debugColor must be #RRGGBB, was \"$text\"" }.groupValues[1].toInt(16)
    }
}
