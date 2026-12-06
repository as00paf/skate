package com.pafoid.skate.editor.animation.controllereditor

import com.pafoid.skate.editor.commands.animation.ControllerAction
import com.pafoid.skate.engine.animation.graph.StateDef
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.getComponent

/** Per-state IK weight edits of the Animator window (ANI-30). */
class StateIkWeightEdits(private val controller: AnimatorWindowController) {

    /** Chain names of the preview character's `IkSetup` that [state] does not list yet (the "add" picker). */
    fun options(state: StateDef): List<String> =
        controller.preview?.gameObject?.getComponent<IkSetup>()?.chains?.map { it.name }?.filter { it !in state.ik }?.distinct() ?: emptyList()

    /** True when the preview character has an `IkSetup` chain named [chain] (else the inspector warns). */
    fun isKnown(chain: String): Boolean? = controller.preview?.gameObject?.getComponent<IkSetup>()?.chains?.any { it.name == chain }

    /**
     * Adds an IK weight to [state] for [chain], or for the first chain on offer, else a placeholder name. It starts at
     * 0: listing a chain is how a state turns it off, since unlisted chains keep weight 1.
     */
    fun add(state: String, chain: String? = null): String? {
        val s = controller.asset?.states?.firstOrNull { it.name == state } ?: return null
        val name = chain ?: options(s).firstOrNull() ?: generateSequence(1) { it + 1 }.map { if (it == 1) "chain" else "chain$it" }.first { it !in s.ik }
        return name.takeIf { controller.edit(ControllerAction.SET_STATE) { e -> e.setIkWeight(state, name, 0f) } }
    }

    fun set(state: String, chain: String, weight: Float) = controller.edit(ControllerAction.SET_STATE) { it.setIkWeight(state, chain, weight) }

    fun rename(state: String, old: String, new: String) = controller.edit(ControllerAction.SET_STATE) { it.renameIkWeight(state, old, new.trim()) }

    fun remove(state: String, chain: String) = controller.edit(ControllerAction.SET_STATE) { it.removeIkWeight(state, chain) }

    /** The IK weight [chain] has on the playing preview character now, crossfades included (null when not playing). */
    fun live(chain: String): Float? = controller.liveMachine?.ikWeight(chain)
}
