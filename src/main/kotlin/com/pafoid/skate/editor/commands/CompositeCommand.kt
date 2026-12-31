package com.pafoid.skate.editor.commands

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene

class CompositeCommand(
    override val labelKey: String,
    private val steps: List<() -> Command?>,
    private val scene: Scene? = null,
    private val selectAfter: ((List<Command>) -> List<GameObject>)? = null,
) : Command {
    private var built: List<Command>? = null
    private var selectionBefore: List<GameObject> = emptyList()

    val commands: List<Command> get() = built.orEmpty()

    override val labelArgs: List<Any> get() = listOf(commands.size)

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

    override fun wasSuccessful(): Boolean = commands.isNotEmpty()

    override fun getTargetName(): String? = commands.singleOrNull()?.getTargetName() ?: commands.firstOrNull()?.getTargetName()
}

fun List<Command>.asOneStep(key: String): Command =
    singleOrNull() ?: CompositeCommand(key, map { command -> { command } })

fun commandForEach(
    key: String,
    objects: List<GameObject>,
    scene: Scene,
    selectAfter: ((List<Command>) -> List<GameObject>)? = null,
    step: (GameObject) -> Command?,
): Command? {
    if (objects.isEmpty()) return null
    val steps = objects.map { go -> { step(go) } }
    return if (steps.size == 1) steps.single()() else CompositeCommand(key, steps, scene, selectAfter)
}
