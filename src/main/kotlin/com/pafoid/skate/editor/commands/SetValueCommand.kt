package com.pafoid.skate.editor.commands

open class SetValueCommand<T>(
    protected val before: T,
    protected val after: T,
    private val target: () -> String? = { null },
    private val set: (T) -> Unit,
) : Command {
    open val isNoOp: Boolean get() = before == after

    override fun execute() = set(after)
    override fun undo() = set(before)
    override fun getTargetName(): String? = target()
}

class KeyedSetValueCommand<T>(
    override val labelKey: String,
    targetName: String?,
    before: T,
    after: T,
    set: (T) -> Unit,
) : SetValueCommand<T>(before, after, { targetName }, set)
