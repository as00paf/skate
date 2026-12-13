package com.pafoid.skate.engine.assets.ai

import com.pafoid.skate.engine.assets.loading.GuidAssetCache
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException

enum class PatrolMode { LOOP, PING_PONG, RANDOM }

/** Metres, degrees and seconds. Values set on the AI component override the profile's. */
@Serializable
data class AiProfile(
    var version: Int = VERSION,
    var sightRange: Float = 25f,
    var fieldOfView: Float = 110f,
    var eyeHeight: Float = 1.6f,
    var sightLayers: Int = ALL_LAYERS,
    /** Seconds a target must be seen before it counts. */
    var reactionTime: Float = 0.4f,
    /** Seconds a lost target is remembered. */
    var memoryTime: Float = 5f,
    // Hearing: [hearingRange] multiplies each noise's loudness.
    var hearing: Boolean = true,
    var hearingRange: Float = 1f,
    // Combat: [preferredRange] 0 is melee; [aimError] is the random spread in degrees.
    var preferredRange: Float = 0f,
    var aimError: Float = 3f,
    var burstShots: Int = 3,
    var burstPause: Float = 0.8f,
    var strafe: Boolean = false,
    // [fleeHealth] is a share of health (0: never flees).
    var fleeHealth: Float = 0f,
    var fleeTime: Float = 4f,
    var alertAllies: Float = 15f,
    // Patrol: [patrolRoute] names an object whose children, in order, are the points.
    var patrolRoute: String = "",
    var patrolMode: PatrolMode = PatrolMode.LOOP,
    var wanderRadius: Float = 6f,
    var idleTime: Float = 2f,
) {
    fun encode(): String = JSON.encodeToString(serializer(), copy(version = VERSION))

    companion object {
        const val EXTENSION = "aiprofile"
        const val VERSION = 1
        private val JSON = Json { prettyPrint = true; encodeDefaults = true; ignoreUnknownKeys = true }

        /** An [IOException] for non-JSON or a newer [VERSION]. */
        fun decode(text: String): AiProfile {
            val element = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrElse { throw IOException("not an .$EXTENSION file", it) }
            val version = element["version"]?.jsonPrimitive?.intOrNull ?: VERSION
            if (version > VERSION) throw IOException(".$EXTENSION version $version is newer than this engine reads ($VERSION)")
            return runCatching { JSON.decodeFromJsonElement(serializer(), element) }.getOrElse { throw IOException("bad .$EXTENSION: ${it.message}", it) }
        }
    }
}

object AiProfiles : GuidAssetCache<AiProfile>(AiProfile.EXTENSION, { AiProfile.decode(it.toString(Charsets.UTF_8)) })
