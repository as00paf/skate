package com.pafoid.skate.engine.gameplay.achievements

import com.pafoid.skate.engine.assets.serialization.engineJson
import kotlinx.serialization.Serializable

@Serializable
data class AchievementDefinition(
    val id: String,
    val titleKey: String,
    val descriptionKey: String,
    val icon: String? = null,
    val hidden: Boolean = false,
    val goal: Int = 1,
    /** A counter name: [AchievementService.addStat] on it feeds this achievement's progress. */
    val stat: String? = null,
    val points: Int = 0,
    /** The Steam achievement (its API name in Steamworks) that unlocks with this one; null for none. */
    val steamName: String? = null,
)

/** The `.achievements` asset: one per game. */
@Serializable
data class AchievementSet(val achievements: List<AchievementDefinition> = emptyList()) {
    fun validate(): List<String> {
        val problems = mutableListOf<String>()
        val seen = HashSet<String>()
        for (definition in achievements) {
            if (definition.id.isBlank()) {
                problems += "An achievement has a blank id"
            } else if (!seen.add(definition.id)) {
                problems += "Achievement '${definition.id}' is defined twice"
            }
            if (definition.goal < 1) {
                problems += "Achievement '${definition.id}' has goal ${definition.goal}, which must be at least 1"
            }
            if (definition.points < 0) problems += "Achievement '${definition.id}' gives negative points"
        }
        return problems
    }

    fun encode(): String = engineJson.encodeToString(serializer(), this)

    companion object {
        const val EXTENSION = "achievements"

        /** Where a game keeps it: `Assets/Data/<FILE_NAME>`. */
        const val FILE_NAME = "game.$EXTENSION"

        fun decode(text: String): AchievementSet = engineJson.decodeFromString(serializer(), text)
    }
}
