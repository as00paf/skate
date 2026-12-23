package com.pafoid.skate.engine.gameplay.skills

import com.pafoid.skate.engine.assets.serialization.engineJson
import com.pafoid.skate.engine.gameplay.stats.StatOp
import kotlinx.serialization.Serializable
import kotlin.math.pow
import kotlin.math.roundToLong

@Serializable
data class SkillTree(val id: String, val nameKey: String, val icon: String = "")

@Serializable
data class SkillRequirement(val skill: String, val rank: Int = 1)

@Serializable
data class SkillModifier(val stat: String, val op: StatOp, val amount: Float)

/** What using a skill costs and gives its caster; the effect itself is game code reacting to [SkillActivated]. */
@Serializable
data class ActiveSkill(
    /** Seconds before the skill can be used again. */
    val cooldown: Float = 0f,
    val costStat: String = "",
    val costAmount: Float = 0f,
    /** Seconds the [modifiers] last. */
    val duration: Float = 0f,
    val modifiers: List<SkillModifier> = emptyList(),
)

@Serializable
data class SkillDefinition(
    val id: String,
    val tree: String,
    val nameKey: String,
    val descriptionKey: String,
    val icon: String = "",
    val column: Int = 0,
    val row: Int = 0,
    val maxRank: Int = 1,
    /** Points for each rank. */
    val cost: Int = 1,
    val requires: List<SkillRequirement> = emptyList(),
    /** One of [requires] is enough. */
    val requiresAny: Boolean = false,
    val requiresLevel: Int = 1,
    val requiresQuests: List<String> = emptyList(),
    /** Skills that cannot be unlocked together with this one, whichever side lists the other. */
    val excludes: List<String> = emptyList(),
    /** Not shown in the tree until it has a rank. */
    val hidden: Boolean = false,
    /** Permanent bonuses, applied once per rank. */
    val modifiers: List<SkillModifier> = emptyList(),
    /** Null for a passive skill. */
    val active: ActiveSkill? = null,
) {
    internal fun requirementsMet(rank: (String) -> Int): Boolean {
        val met = requires.count { rank(it.skill) >= it.rank }
        return if (requiresAny && requires.isNotEmpty()) met > 0 else met == requires.size
    }
}

/** With [maxLevel] 1 the game has no levels, and gives points directly. */
@Serializable
data class LevelCurve(
    val maxLevel: Int = 1,
    val baseXp: Int = 100,
    val growth: Double = 1.5,
    val pointsPerLevel: Int = 1,
    val startingPoints: Int = 0,
) {
    /** XP that takes a character from [level] to the next one: `baseXp * growth^(level - 1)`, rounded. */
    fun xpFor(level: Int): Long = (baseXp * growth.pow(level - 1)).roundToLong().coerceAtLeast(1)
}

/** The `.skills` asset: one per game. */
@Serializable
data class SkillSet(
    val trees: List<SkillTree> = emptyList(),
    val skills: List<SkillDefinition> = emptyList(),
    val levels: LevelCurve = LevelCurve(),
    /** Whether players can take skills back. */
    val refunds: Boolean = true,
) {
    /** Why the set cannot be used; empty when it can. */
    fun validate(): List<String> = SkillSetValidator(this).problems()

    /**
     * Likely mistakes that do not stop the set from working. Quests and stats live in other files, so they are only
     * checked against [quests] and [stats] when given.
     */
    fun warnings(quests: Set<String>? = null, stats: Set<String>? = null): List<String> =
        SkillSetValidator(this).warnings(quests, stats)

    fun encode(): String = engineJson.encodeToString(serializer(), this)

    companion object {
        const val EXTENSION = "skills"

        /** Where a game keeps it: `Assets/Data/<FILE_NAME>`. */
        const val FILE_NAME = "game.$EXTENSION"

        fun decode(text: String): SkillSet = engineJson.decodeFromString(serializer(), text)
    }
}
