package com.pafoid.skate.engine.gameplay.skills

import java.io.DataInputStream
import java.io.DataOutputStream

/**
 * XP, points, ranks, slots and cooldowns of one profile. Only [SkillService] changes it. It stays valid after a load.
 */
@Suppress("TooManyFunctions")
class SkillProgress internal constructor(private val curve: () -> LevelCurve) {
    var level = 1
        private set

    /** XP gained since the current level was reached. */
    var xp = 0L
        private set

    /** XP still missing to the next level; 0 at the last one. */
    val xpToNext: Long get() = if (level >= curve().maxLevel) 0 else (curve().xpFor(level) - xp).coerceAtLeast(1)

    /** Points left to spend. */
    val points: Int
        get() {
            val spent = paid.values.sumOf { ranks -> ranks.sumOf { it.toLong() } }
            return (curve().startingPoints + earned - spent).coerceIn(0, Int.MAX_VALUE.toLong()).toInt()
        }

    /** The rank of each unlocked skill. */
    val ranks: Map<String, Int> get() = paid.mapValues { it.value.size }

    /** The skill in each slot. */
    val slots: Map<String, String> get() = slotSkills.toMap()

    private var earned = 0L
    private val paid = LinkedHashMap<String, MutableList<Int>>()
    private val slotSkills = LinkedHashMap<String, String>()
    private val cooldowns = LinkedHashMap<String, Float>()

    fun rank(skill: String): Int = paid[skill]?.size ?: 0

    /** Seconds until [skill] can be used again. */
    fun cooldown(skill: String): Float = cooldowns[skill] ?: 0f

    internal fun addPoints(amount: Int) {
        earned += amount
    }

    /** The XP used: what is above the last level is lost. */
    internal fun addXp(amount: Long): Long {
        var left = amount
        while (left > 0 && xpToNext > 0) {
            val missing = xpToNext
            if (left < missing) {
                xp += left
                return amount
            }
            left -= missing
            level++
            xp = 0
            addPoints(curve().pointsPerLevel)
        }
        return amount - left
    }

    /** Keeps what each rank cost, so that a refund gives back exactly that even if the game's costs change. */
    internal fun addRank(skill: String, cost: Int) {
        paid.getOrPut(skill) { ArrayList() } += cost
    }

    /** The points the last rank gives back. */
    internal fun removeRank(skill: String): Int {
        val costs = paid[skill] ?: return 0
        val cost = costs.removeAt(costs.lastIndex)
        if (costs.isEmpty()) paid.remove(skill)
        return cost
    }

    internal fun setSlot(slot: String, skill: String?) {
        if (skill == null) slotSkills.remove(slot) else slotSkills[slot] = skill
    }

    internal fun startCooldown(skill: String, seconds: Float) {
        if (seconds > 0f) cooldowns[skill] = seconds else cooldowns.remove(skill)
    }

    /** The skills whose cooldown ended in this step. */
    internal fun tick(dt: Float): List<String> {
        cooldowns.replaceAll { _, left -> left - dt }
        val ready = cooldowns.filterValues { it <= 0f }.keys.toList()
        cooldowns.keys.removeAll(ready.toSet())
        return ready
    }

    /** Drops what [skills] no longer has; the points of a dropped rank are free again. */
    internal fun retain(skills: Map<String, SkillDefinition>) {
        paid.keys.retainAll(skills.keys)
        for ((id, costs) in paid) {
            while (costs.size > skills.getValue(id).maxRank) costs.removeAt(costs.lastIndex)
        }
        slotSkills.values.retainAll(skills.keys)
        cooldowns.keys.retainAll(skills.keys)
    }

    internal fun clear() {
        level = 1
        xp = 0
        earned = 0
        paid.clear()
        slotSkills.clear()
        cooldowns.clear()
    }

    internal fun write(out: DataOutputStream) {
        out.writeInt(level)
        out.writeLong(xp)
        out.writeLong(earned)
        out.writeInt(paid.size)
        for ((skill, costs) in paid) {
            out.writeUTF(skill)
            out.writeInt(costs.size)
            costs.forEach(out::writeInt)
        }
        out.writeInt(slotSkills.size)
        for ((slot, skill) in slotSkills) {
            out.writeUTF(slot)
            out.writeUTF(skill)
        }
        out.writeInt(cooldowns.size)
        for ((skill, left) in cooldowns) {
            out.writeUTF(skill)
            out.writeFloat(left)
        }
    }

    internal fun read(input: DataInputStream) {
        clear()
        level = input.readInt()
        xp = input.readLong()
        earned = input.readLong()
        repeat(input.readInt()) {
            val skill = input.readUTF()
            repeat(input.readInt()) { addRank(skill, input.readInt()) }
        }
        repeat(input.readInt()) { slotSkills[input.readUTF()] = input.readUTF() }
        repeat(input.readInt()) { cooldowns[input.readUTF()] = input.readFloat() }
    }
}
