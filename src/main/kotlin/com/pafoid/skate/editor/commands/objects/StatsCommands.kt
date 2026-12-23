package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.KeepsSceneData
import com.pafoid.skate.engine.ecs.components.StatsComponent
import com.pafoid.skate.engine.gameplay.stats.StatEntry
import com.pafoid.skate.engine.gameplay.stats.StatModifier
import com.pafoid.skate.engine.gameplay.stats.StatModifierHandle

/** Writes the stat [entry] into the component's definitions (replacing the line of the same name, else appending). */
class SetStatCommand(private val component: StatsComponent, private val entry: StatEntry) : Command {
    private val before = component.stats.toList()
    private val after = before.toMutableList().also { lines ->
        val line = StatEntry.format(entry)
        val index = lines.indexOfFirst { StatEntry.parse(it)?.name == entry.name }
        if (index >= 0) lines[index] = line else lines.add(line)
    }

    val isNoOp: Boolean get() = before == after

    override fun execute() = restore(after)

    override fun undo() = restore(before)

    override fun getDisplayName(): String = javaClass.simpleName

    override fun getTargetName(): String = entry.name

    private fun restore(lines: List<String>) {
        component.stats.clear()
        component.stats.addAll(lines)
        component.reset()
    }
}

/** Adds [modifier] to the component's live stats; undo removes it. Live state, not saved with the scene. */
class AddStatModifierCommand(
    private val component: StatsComponent,
    private val modifier: StatModifier,
) : Command, KeepsSceneData {
    private var handle: StatModifierHandle? = null

    override fun execute() {
        handle = component.set.addModifier(modifier)
    }

    override fun undo() {
        handle?.let { component.set.removeModifier(it) }
        handle = null
    }

    override fun getDisplayName(): String = javaClass.simpleName

    override fun getTargetName(): String = modifier.stat
}

/** Removes the live modifiers whose source is [source]; undo puts them back. */
class RemoveStatModifiersCommand(
    private val component: StatsComponent,
    private val source: String,
) : Command, KeepsSceneData {
    private val removed = component.set.modifiers.filter { it.source == source }

    val isNoOp: Boolean get() = removed.isEmpty()

    override fun execute() {
        component.set.removeBySource(source)
    }

    override fun undo() = removed.forEach { component.set.addModifier(it) }

    override fun getDisplayName(): String = javaClass.simpleName

    override fun getTargetName(): String = source
}
