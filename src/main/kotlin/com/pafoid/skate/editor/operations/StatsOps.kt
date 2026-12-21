package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.objects.AddStatModifierCommand
import com.pafoid.skate.editor.commands.objects.RemoveStatModifiersCommand
import com.pafoid.skate.editor.commands.objects.SetStatCommand
import com.pafoid.skate.editor.operations.OpTargets.ENTITY
import com.pafoid.skate.editor.operations.OpTargets.SCENE
import com.pafoid.skate.editor.operations.OpTargets.componentRef
import com.pafoid.skate.engine.ecs.components.StatsComponent
import com.pafoid.skate.engine.gameplay.stats.StatEntry
import com.pafoid.skate.engine.gameplay.stats.StatModifier
import com.pafoid.skate.engine.gameplay.stats.StatOp
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** An object's stats (Stats inspector): their definitions and base values, and the live modifiers on them. */
object StatsOps {
    const val EDITOR_SOURCE = "editor"

    private val stat = OpParam("stat", OpParamType.STRING, required = true, doc = "Stat name, as stats.list shows it")

    data class SetArgs(
        val target: Ref<StatsComponent>,
        val stat: String,
        val base: Float?,
        val min: Float?,
        val max: Float?,
        val derivedFrom: String?,
        val factor: Float?,
    )

    data class ModifyArgs(
        val target: Ref<StatsComponent>,
        val stat: String,
        val op: StatOp?,
        val amount: Float,
        val duration: Float?,
        val source: String,
        val stackKey: String?,
        val maxStacks: Int,
    )

    private fun optFloat(args: OpArgs, name: String): Float? =
        args.optString(name)?.let { args.float(name, 0f) }

    val list = object : Operation<Ref<StatsComponent>>(
        "stats.list",
        "An entity's stats (base, final value, bounds) and the live modifiers with their remaining time",
        OpKind.QUERY, listOf(SCENE, ENTITY),
    ) {
        override fun parse(args: OpArgs) = componentRef<StatsComponent>(args)

        override fun run(session: EditorSession, args: Ref<StatsComponent>): OpResult {
            val component = args.resolve(session)
            val set = component.set
            val entries = component.stats.mapNotNull(StatEntry::parse)
            return OpResult.Ok(buildJsonObject {
                putJsonArray("stats") {
                    entries.forEach { e ->
                        add(buildJsonObject {
                            put("name", e.name)
                            put("base", set.base(e.name))
                            put("value", set.value(e.name))
                            if (e.min.isFinite()) put("min", e.min)
                            if (e.max.isFinite()) put("max", e.max)
                            if (e.derivedFrom.isNotEmpty()) {
                                put("derivedFrom", e.derivedFrom)
                                put("factor", e.factor)
                            }
                        })
                    }
                }
                putJsonArray("modifiers") {
                    val remaining = set.timedModifiers
                    set.modifiers.forEach { m ->
                        add(buildJsonObject {
                            put("stat", m.stat)
                            put("op", m.op.name)
                            put("amount", m.amount)
                            put("source", m.source?.toString().orEmpty())
                            m.stackKey?.let { put("stackKey", it) }
                            remaining.firstOrNull { it.first === m }?.let { put("remaining", it.second) }
                        })
                    }
                }
            })
        }
    }

    val set = object : Operation<SetArgs>(
        "stats.set",
        "Defines a stat or changes its base, bounds or derivation (derivedFrom, factor); one undo step",
        OpKind.EDIT,
        listOf(
            SCENE, ENTITY, stat,
            OpParam("base", OpParamType.FLOAT, required = false, doc = "Base value (default: unchanged, 0 if new)"),
            OpParam("min", OpParamType.FLOAT, required = false, doc = "Lower bound"),
            OpParam("max", OpParamType.FLOAT, required = false, doc = "Upper bound"),
            OpParam("derivedFrom", OpParamType.STRING, required = false, doc = "Derive from this stat times factor"),
            OpParam("factor", OpParamType.FLOAT, required = false, doc = "Factor of a derived stat (default 1)"),
        ),
    ) {
        override fun parse(args: OpArgs) = SetArgs(
            componentRef(args), args.string("stat"), optFloat(args, "base"), optFloat(args, "min"),
            optFloat(args, "max"), args.optString("derivedFrom"), optFloat(args, "factor"),
        )

        override fun run(session: EditorSession, args: SetArgs): OpResult {
            val component = args.target.resolve(session)
            val old = component.stats.mapNotNull(StatEntry::parse).firstOrNull { it.name == args.stat }
                ?: StatEntry(args.stat)
            val entry = old.copy(
                base = args.base ?: old.base,
                min = args.min ?: old.min,
                max = args.max ?: old.max,
                derivedFrom = args.derivedFrom ?: old.derivedFrom,
                factor = args.factor ?: old.factor,
            )
            if (entry.min > entry.max) throw OpFailure("Stat '${args.stat}': min is above max")
            if (entry.derivedFrom == entry.name) throw OpFailure("Stat '${args.stat}' cannot derive from itself")
            val command = SetStatCommand(component, entry)
            if (command.isNoOp) return edited(false)
            session.execute(command)
            return edited(true)
        }
    }

    val modify = object : Operation<ModifyArgs>(
        "stats.modify",
        "Adds a live modifier to a stat (op ADD|PERCENT_ADD|MULTIPLY, optional duration in seconds), or with no op " +
            "removes every modifier of the source; one undo step. Modifiers are not saved with the scene",
        OpKind.EDIT,
        listOf(
            SCENE, ENTITY, stat,
            OpParam("op", OpParamType.STRING, required = false, doc = "ADD|PERCENT_ADD|MULTIPLY; omit to remove"),
            OpParam("amount", OpParamType.FLOAT, required = false, doc = "Modifier amount"),
            OpParam("duration", OpParamType.FLOAT, required = false, doc = "Seconds until it expires (default: never)"),
            OpParam("source", OpParamType.STRING, required = false, doc = "Who applied it (default: $EDITOR_SOURCE)"),
            OpParam("stackKey", OpParamType.STRING, required = false, doc = "Modifiers sharing a key stack"),
            OpParam("maxStacks", OpParamType.INT, required = false, doc = "Stack limit of the key (default 1)"),
        ),
    ) {
        override fun parse(args: OpArgs) = ModifyArgs(
            componentRef(args), args.string("stat"),
            args.optString("op")?.let { name ->
                StatOp.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
                    ?: throw OpFailure("Unknown op '$name' (${StatOp.entries.joinToString("|")})")
            },
            args.float("amount", 0f), optFloat(args, "duration"), args.optString("source") ?: EDITOR_SOURCE,
            args.optString("stackKey"), args.int("maxStacks", 1),
        )

        override fun run(session: EditorSession, args: ModifyArgs): OpResult {
            val component = args.target.resolve(session)
            val command = if (args.op == null) {
                RemoveStatModifiersCommand(component, args.source).takeUnless { it.isNoOp }
            } else {
                add(component, args, args.op)
            }
            command?.let(session::execute)
            return edited(command != null)
        }
    }

    private fun add(component: StatsComponent, args: ModifyArgs, op: StatOp): Command {
        if (args.stat !in component.set.names) {
            throw OpFailure("Stat '${args.stat}' is not defined (defined: ${component.set.names.joinToString()})")
        }
        val modifier = StatModifier(
            args.stat, op, args.amount, args.source, args.duration, args.stackKey, args.maxStacks,
        )
        return AddStatModifierCommand(component, modifier)
    }

    val all: List<Operation<*>> = listOf(list, set, modify)
}
