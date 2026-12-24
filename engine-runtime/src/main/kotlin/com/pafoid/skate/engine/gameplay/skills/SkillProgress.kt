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
            val spent = bought.values.sumOf { ranks -> ranks.sumOf { it.toLong() } }
            return (curve().startingPoints + earned - spent).coerceIn(0, Int.MAX_VALUE.toLong()).toInt()
        }

    /** The rank of each unlocked skill. */
    val ranks: Map<String, Int> get() = (bought.keys + granted.keys).associateWith(::rank)

    /** The skill chosen for each slot; blank: the slot is empty, even if the character has a default for it. */
    val slots: Map<String, String> get() = slotSkills.toMap()

    private var earned = 0L
    private val bought = LinkedHashMap<String, MutableList<Int>>()
    private val granted = LinkedHashMap<String, Int>()
    private val slotSkills = LinkedHashMap<String, String>()
    private val cooldowns = LinkedHashMap<String, Float>()

    fun rank(skill: String): Int = boughtRanks(skill) + grantedRanks(skill)

    /** The ranks of [skill] paid for with points, even at a cost of 0; only these can be taken back. */
    fun boughtRanks(skill: String): Int = bought[skill]?.size ?: 0

    /** The ranks of [skill] given for free, which stay for good. */
    fun grantedRanks(skill: String): Int = granted[skill] ?: 0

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
    internal fun buyRank(skill: String, cost: Int) {
        bought.getOrPut(skill) { ArrayList() } += cost
    }

    internal fun grantRank(skill: String) {
        granted[skill] = grantedRanks(skill) + 1
    }

    /** Takes back the last bought rank and returns its cost. A skill without a rank left leaves its slots. */
    internal fun removeBoughtRank(skill: String): Int {
        val costs = bought[skill] ?: return 0
        val cost = costs.removeAt(costs.lastIndex)
        if (costs.isEmpty()) bought.remove(skill)
        if (rank(skill) == 0) slotSkills.replaceAll { _, held -> if (held == skill) "" else held }
        return cost
    }

    internal fun setSlot(slot: String, skill: String?) {
        slotSkills[slot] = skill.orEmpty()
    }

    internal fun resetSlot(slot: String) {
        slotSkills.remove(slot)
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

    /** Drops what [skills] no longer has, bought ranks before granted ones, and frees the points of dropped ranks. */
    internal fun retain(skills: Map<String, SkillDefinition>) {
        bought.keys.retainAll(skills.keys)
        granted.keys.retainAll(skills.keys)
        granted.replaceAll { id, count -> count.coerceAtMost(skills.getValue(id).maxRank) }
        for (id in bought.keys.toList()) {
            while (boughtRanks(id) > 0 && rank(id) > skills.getValue(id).maxRank) removeBoughtRank(id)
        }
        slotSkills.values.retainAll(skills.keys + "")
        cooldowns.keys.retainAll(skills.keys)
    }

    internal fun clear() {
        level = 1
        xp = 0
        earned = 0
        bought.clear()
        granted.clear()
        slotSkills.clear()
        cooldowns.clear()
    }

    internal fun write(out: DataOutputStream) {
        out.writeInt(level)
        out.writeLong(xp)
        out.writeLong(earned)
        out.writeInt(bought.size)
        for ((skill, costs) in bought) {
            out.writeUTF(skill)
            out.writeInt(costs.size)
            costs.forEach(out::writeInt)
        }
        out.writeInt(granted.size)
        for ((skill, count) in granted) {
            out.writeUTF(skill)
            out.writeInt(count)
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
            repeat(input.readInt()) { buyRank(skill, input.readInt()) }
        }
        repeat(input.readInt()) { granted[input.readUTF()] = input.readInt() }
        repeat(input.readInt()) { slotSkills[input.readUTF()] = input.readUTF() }
        repeat(input.readInt()) { cooldowns[input.readUTF()] = input.readFloat() }
    }
}
