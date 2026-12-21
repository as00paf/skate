package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.InputContextComponent
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.gameplay.InputContextLeases
import com.pafoid.skate.engine.gameplay.InputContextRequest
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.InputContextStack
import com.pafoid.skate.engine.input.ProjectContext
import java.util.Collections
import java.util.IdentityHashMap

/**
 * Holds each [InputContextComponent]'s context on [stack] while its object (and the component) is enabled and the
 * scene plays. Disabling or removing the object, stopping play or loading a scene pops it again.
 */
class InputContextSystem(
    stack: InputContextStack,
    /** Null: built-in priority and blocking. */
    private val projectContext: (String) -> ProjectContext? = { null },
) : System(priority = ExecutionPriority.EARLY) {
    override val runsInEditMode: Boolean get() = true

    override val runsAfter get() = listOf(InputSystem::class)

    private val leases = InputContextLeases(stack)
    private val live = Collections.newSetFromMap(IdentityHashMap<Any, Boolean>())
    private val contexts = query(InputContextComponent::class)

    override fun init(scene: Scene) {
        super.init(scene)
        leases.releaseAll()
    }

    override fun update(dt: Float) {
        if (!scene.isRunning) {
            leases.releaseAll()
            return
        }
        live.clear()
        contexts.forEach { go ->
            val c = go.getComponent<InputContextComponent>() ?: return@forEach
            if (!c.enabled) return@forEach
            leases.hold(c, if (c.contextId.isBlank()) emptyList() else listOf(request(c.contextId)))
            live += c
        }
        leases.retainOnly(live)
    }

    override fun destroy() {
        leases.releaseAll()
        super.destroy()
    }

    private fun request(id: String): InputContextRequest =
        projectContext(id)?.let { InputContextRequest(InputContext(it.id), it.priority, it.blocking) }
            ?: InputContextRequest(InputContext(id))
}
