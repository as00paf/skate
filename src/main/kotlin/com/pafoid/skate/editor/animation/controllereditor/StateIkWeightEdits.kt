package com.pafoid.skate.editor.animation.controllereditor

import com.pafoid.skate.editor.commands.animation.ControllerAction
import com.pafoid.skate.engine.animation.graph.StateDef
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.getComponent

class StateIkWeightEdits(private val controller: AnimatorWindowController) {

    fun options(state: StateDef): List<String> =
        controller.preview?.gameObject?.getComponent<IkSetup>()?.chains?.map { it.name }?.filter { it !in state.ik }?.distinct() ?: emptyList()

    fun isKnown(chain: String): Boolean? = controller.preview?.gameObject?.getComponent<IkSetup>()?.chains?.any { it.name == chain }

    fun add(state: String, chain: String? = null): String? {
        val s = controller.asset?.states?.firstOrNull { it.name == state } ?: return null
        val name = chain ?: options(s).firstOrNull() ?: generateSequence(1) { it + 1 }.map { if (it == 1) "chain" else "chain$it" }.first { it !in s.ik }
        return name.takeIf { controller.edit(ControllerAction.SET_STATE) { e -> e.setIkWeight(state, name, 0f) } }
    }

    fun set(state: String, chain: String, weight: Float) = controller.edit(ControllerAction.SET_STATE) { it.setIkWeight(state, chain, weight) }

    fun rename(state: String, old: String, new: String) = controller.edit(ControllerAction.SET_STATE) { it.renameIkWeight(state, old, new.trim()) }

    fun remove(state: String, chain: String) = controller.edit(ControllerAction.SET_STATE) { it.removeIkWeight(state, chain) }

    fun live(chain: String): Float? = controller.liveMachine?.ikWeight(chain)
}
