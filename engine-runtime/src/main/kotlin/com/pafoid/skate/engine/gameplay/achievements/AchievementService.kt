package com.pafoid.skate.engine.gameplay.achievements

import com.pafoid.skate.engine.assets.save.SaveGame
import com.pafoid.skate.engine.assets.save.SaveParticipant
import com.pafoid.skate.engine.assets.save.SaveSections
import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.events.GameplayEvent
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException

data class AchievementProgressed(val id: String, val value: Int, val goal: Int) :
    GameplayEvent("achievement.progressed")

/** Published once per achievement, until [AchievementService.reset]. */
data class AchievementUnlocked(val definition: AchievementDefinition) : GameplayEvent("achievement.unlocked")

/**
 * Progress and unlocks for one game's [AchievementSet]. Progress is per save slot: [write] and [read] keep it in the
 * `achievements` section. Unknown ids are warned about once and ignored.
 */
@Suppress("TooManyFunctions")
class AchievementService(
    private val publish: (Event) -> Unit = {},
    private val clock: () -> Long = System::currentTimeMillis,
    private val warn: (String) -> Unit = {},
) : SaveParticipant {
    private var definitions: Map<String, AchievementDefinition> = emptyMap()
    private val progress = HashMap<String, Int>()
    private val unlockTimes = HashMap<String, Long>()

    /** Epoch milliseconds of each unlock. */
    val unlockedAt: Map<String, Long> get() = unlockTimes
    private val stats = HashMap<String, Int>()
    private val warned = HashSet<String>()

    val all: List<AchievementDefinition> get() = definitions.values.toList()

    fun define(set: AchievementSet) {
        val problems = set.validate()
        if (problems.isNotEmpty()) warn("Achievements ignored: ${problems.joinToString("; ")}")
        definitions = if (problems.isEmpty()) set.achievements.associateBy { it.id } else emptyMap()
        progress.keys.retainAll(definitions.keys)
        unlockTimes.keys.retainAll(definitions.keys)
        warned.clear()
    }

    fun progress(id: String): Int = progress[id] ?: 0

    /** 0 for an unknown achievement, which is warned about once. */
    fun goal(id: String): Int = known(id)?.goal ?: 0

    fun isUnlocked(id: String): Boolean = id in unlockedAt

    fun report(id: String, amount: Int = 1) = change(id) { progress(id) + amount.coerceAtLeast(0) }

    fun unlock(id: String) = change(id) { it.goal }

    /** Adds to the counter [stat], and so to the progress of every achievement fed by it. */
    fun addStat(stat: String, amount: Int = 1) {
        stats[stat] = (stats[stat] ?: 0) + amount
        val total = stats.getValue(stat)
        definitions.values.filter { it.stat == stat }.forEach { change(it.id) { total } }
    }

    fun reset(id: String? = null) {
        if (id == null) {
            progress.clear()
            unlockTimes.clear()
            stats.clear()
        } else {
            progress.remove(id)
            unlockTimes.remove(id)
        }
    }

    private fun change(id: String, newValue: (AchievementDefinition) -> Int) {
        val definition = known(id) ?: return
        val value = newValue(definition).coerceIn(0, definition.goal)
        if (isUnlocked(id) || value == progress(id)) return
        progress[id] = value
        publish(AchievementProgressed(id, value, definition.goal))
        if (value >= definition.goal) {
            unlockTimes[id] = clock()
            publish(AchievementUnlocked(definition))
        }
    }

    private fun known(id: String): AchievementDefinition? {
        val definition = definitions[id]
        if (definition == null && warned.add(id)) warn("Unknown achievement '$id'")
        return definition
    }

    override fun write(save: SaveGame) {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(progress.size)
            for ((id, value) in progress) {
                out.writeUTF(id)
                out.writeInt(value)
                out.writeLong(unlockTimes[id] ?: NOT_UNLOCKED)
            }
            out.writeInt(stats.size)
            for ((name, value) in stats) {
                out.writeUTF(name)
                out.writeInt(value)
            }
        }
        save.put(SECTION, bytes.toByteArray())
    }

    /** A save without the section, or an unreadable one, loads as no progress. Ids no longer defined are dropped. */
    override fun read(save: SaveGame) {
        reset()
        val bytes = save[SECTION] ?: return
        try {
            DataInputStream(ByteArrayInputStream(bytes)).use { input ->
                repeat(input.readInt()) {
                    val id = input.readUTF()
                    val value = input.readInt()
                    val at = input.readLong()
                    if (id in definitions) {
                        progress[id] = value
                        if (at != NOT_UNLOCKED) unlockTimes[id] = at
                    }
                }
                repeat(input.readInt()) { stats[input.readUTF()] = input.readInt() }
            }
        } catch (e: IOException) {
            reset()
            warn("The save's achievements are unreadable and were not loaded: ${e.message}")
        }
    }

    companion object {
        val SECTION = SaveSections.game("achievements")
        private const val NOT_UNLOCKED = -1L
    }
}
