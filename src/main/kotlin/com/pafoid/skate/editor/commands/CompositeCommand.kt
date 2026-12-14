package com.pafoid.skate.editor.commands

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene

class CompositeCommand(
    override val displayNameKey: String,
    private val fallbackName: String,
    private val steps: List<() -> Command?>,
    private val scene: Scene? = null,
    private val selectAfter: ((List<Command>) -> List<GameObject>)? = null,
) : ExecutionTrackedCommand, KeyedCommand {
    private var built: List<Command>? = null
    private var selectionBefore: List<GameObject> = emptyList()

    val commands: List<Command> get() = built.orEmpty()

    override val displayNameArgs: List<Any> get() = listOf(commands.size)

    override fun execute() {
        val existing = built
        if (existing == null) {
            selectionBefore = scene?.selectedGameObjects.orEmpty()
            built = steps.mapNotNull { step -> step()?.also { it.execute() } }
        } else {
            existing.forEach { it.execute() }
        }
        selectAfter?.let { pick -> scene?.setSelection(pick(commands)) }
    }

    override fun undo() {
        commands.asReversed().forEach { it.undo() }
        scene?.setSelection(selectionBefore)
    }

    /** False when every step was skipped: nothing changed, so nothing goes into the history. */
    override fun wasSuccessful(): Boolean = commands.isNotEmpty()

    override fun getDisplayName(): String = "$fallbackName (${commands.size})"

    override fun getTargetName(): String? = commands.singleOrNull()?.getTargetName() ?: commands.firstOrNull()?.getTargetName()
}

/**
 * One undo step for [objects]: [step]'s command alone for one object, a [CompositeCommand] built from [step] for
 * several. Null when there is nothing to do.
 */
fun commandForEach(
    key: String,
    name: String,
    objects: List<GameObject>,
    scene: Scene,
    selectAfter: ((List<Command>) -> List<GameObject>)? = null,
    step: (GameObject) -> Command?,
): Command? {
    if (objects.isEmpty()) return null
    val single = objects.singleOrNull()
    return if (single != null) step(single) else CompositeCommand(key, name, objects.map { go -> { step(go) } }, scene, selectAfter)
}
