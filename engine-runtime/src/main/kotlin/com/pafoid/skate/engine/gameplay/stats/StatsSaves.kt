package com.pafoid.skate.engine.gameplay.stats

import com.pafoid.skate.engine.assets.save.SaveGame
import com.pafoid.skate.engine.assets.save.SaveParticipant
import com.pafoid.skate.engine.assets.save.SaveSections
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.StatsComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.requireComponent
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException

/**
 * Base values and the timed modifiers of every object with a [StatsComponent], keyed by object name (the first object
 * of a name takes it on load). Permanent modifiers belong to their source and are not saved.
 */
class StatsSaves(
    private val scene: () -> Scene?,
    private val warn: (String) -> Unit = {},
) : SaveParticipant {

    override fun write(save: SaveGame) {
        val owners = withStats().filter { it.name.isNotEmpty() }
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(owners.size)
            for (go in owners) {
                val component = go.requireComponent<StatsComponent>()
                val set = component.set
                out.writeUTF(go.name)
                val bases = component.stats.mapNotNull(StatEntry::parse)
                    .filter { it.derivedFrom.isEmpty() }
                    .map { it.name }
                out.writeInt(bases.size)
                bases.forEach { out.writeUTF(it); out.writeFloat(set.base(it)) }
                val timed = set.timedModifiers
                out.writeInt(timed.size)
                for ((m, left) in timed) {
                    out.writeUTF(m.stat)
                    out.writeInt(m.op.ordinal)
                    out.writeFloat(m.amount)
                    out.writeFloat(left)
                    out.writeFloat(m.duration ?: left)
                    out.writeUTF(m.stackKey.orEmpty())
                    out.writeInt(m.maxStacks)
                }
            }
        }
        save.put(SECTION, bytes.toByteArray())
    }

    /** A save without the section, or an unreadable one, leaves the scene's stats as they are. */
    override fun read(save: SaveGame) {
        val bytes = save[SECTION] ?: return
        val root = scene() ?: return
        try {
            DataInputStream(ByteArrayInputStream(bytes)).use { input ->
                repeat(input.readInt()) {
                    val target = root.findByName(input.readUTF())?.getComponent<StatsComponent>()
                    val set = target?.set
                    repeat(input.readInt()) {
                        val name = input.readUTF()
                        val value = input.readFloat()
                        if (set != null && name in set.names) set.setBase(name, value)
                    }
                    set?.clearTimedModifiers()
                    repeat(input.readInt()) {
                        val stat = input.readUTF()
                        val op = StatOp.entries.getOrNull(input.readInt()) ?: StatOp.ADD
                        val amount = input.readFloat()
                        val left = input.readFloat()
                        val duration = input.readFloat()
                        val key = input.readUTF().ifEmpty { null }
                        val stacks = input.readInt()
                        val modifier = StatModifier(stat, op, amount, null, duration, key, stacks)
                        if (set != null && stat in set.names) set.addModifier(modifier, left)
                    }
                }
            }
        } catch (e: IOException) {
            warn("The save's stats are unreadable and were not loaded: ${e.message}")
        }
    }

    private fun withStats(): List<GameObject> {
        val found = ArrayList<GameObject>()
        fun walk(node: GameObject) {
            for (child in node.children) {
                if (child.getComponent<StatsComponent>() != null) found += child
                walk(child)
            }
        }
        scene()?.let(::walk)
        return found
    }

    companion object {
        val SECTION = SaveSections.game("stats")
    }
}
