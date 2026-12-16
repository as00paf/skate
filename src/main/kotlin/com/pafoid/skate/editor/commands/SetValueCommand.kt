package com.pafoid.skate.editor.commands

/**
 * Sets one value and restores the previous one on undo. [set] writes a value plus whatever must follow the write (for
 * example `graphicsSettings().applyToEngine()`), so execute, undo and redo all run it. [before] and [after] are taken
 * once, at construction: copy mutable values before passing them.
 *
 * A subclass is named by its `command.<Class>` string key ([CommandNames]); [KeyedSetValueCommand] serves many
 * properties under one class and names itself through a key.
 */
open class SetValueCommand<T>(
    protected val before: T,
    protected val after: T,
    private val target: () -> String? = { null },
    private val set: (T) -> Unit,
) : Command {
    /** True when executing would change nothing: callers skip the command instead of pushing an empty undo step. */
    open val isNoOp: Boolean get() = before == after

    override fun execute() = set(after)
    override fun undo() = set(before)
    override fun getDisplayName(): String = javaClass.simpleName
    override fun getTargetName(): String? = target()
}

/** A [SetValueCommand] named by [displayNameKey], for one class that sets many properties (environment, look). */
class KeyedSetValueCommand<T>(
    override val displayNameKey: String,
    targetName: String?,
    before: T,
    after: T,
    set: (T) -> Unit,
) : SetValueCommand<T>(before, after, { targetName }, set), KeyedCommand {
    override fun getDisplayName(): String = displayNameKey
}
