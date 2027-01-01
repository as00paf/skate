package com.pafoid.skate.engine.animation.graph

/**
 * Every operation validates by rebuilding the asset: on failure it throws a [ControllerException] and [asset] is
 * left unchanged. Take `editor.asset` before and after an edit for undo snapshots.
 */
class ControllerEditor(asset: AnimationControllerAsset) {
    var asset: AnimationControllerAsset = asset
        private set

    private inline fun edit(change: AnimationControllerAsset.() -> AnimationControllerAsset): AnimationControllerAsset {
        asset = asset.change()
        return asset
    }

    fun addState(state: StateDef) = edit { copy(states = states + state) }

    fun updateState(name: String, change: (StateDef) -> StateDef) = edit {
        requireController(states.any { it.name == name }, ControllerProblem.UNKNOWN_STATE, name)
        copy(states = states.map { if (it.name == name) change(it) else it })
    }

    /** The default moves to the first remaining state. */
    fun removeState(name: String) = edit {
        requireController(states.any { it.name == name }, ControllerProblem.UNKNOWN_STATE, name)
        val remaining = states.filter { it.name != name }
        requireController(remaining.isNotEmpty(), ControllerProblem.NO_STATES)
        copy(
            states = remaining,
            defaultState = if (defaultState == name) remaining.first().name else defaultState,
            transitions = transitions.filter { it.from != name && it.to != name }.map { it.copy(exceptFrom = it.exceptFrom - name) },
            layout = layout - name,
        )
    }

    fun renameState(old: String, new: String) = edit {
        requireController(states.any { it.name == old }, ControllerProblem.UNKNOWN_STATE, old)
        requireController(new.isNotBlank(), ControllerProblem.STATE_NAME_BLANK)
        requireController(states.none { it.name == new }, ControllerProblem.STATE_NAME_TAKEN, new)
        copy(
            layout = layout[old]?.let { (layout - old) + (new to it) } ?: layout,
            states = states.map { if (it.name == old) it.copy(name = new) else it },
            defaultState = if (defaultState == old) new else defaultState,
            transitions = transitions.map {
                it.copy(
                    from = if (it.from == old) new else it.from,
                    to = if (it.to == old) new else it.to,
                    exceptFrom = it.exceptFrom.map { e -> if (e == old) new else e },
                )
            },
        )
    }

    fun setDefaultState(name: String) = edit { copy(defaultState = name) }

    fun setName(name: String) = edit {
        requireController(name.isNotBlank(), ControllerProblem.CONTROLLER_NAME_BLANK)
        copy(name = name)
    }

    fun addState(base: String, motion: String, pos: NodePos?): String {
        val name = freeStateName(base)
        edit { copy(states = states + StateDef(name, motion), layout = if (pos != null) layout + (name to pos) else layout) }
        return name
    }

    /** With [withTransitions] the copy also gets every transition into and out of the original, Any State included. */
    fun duplicateState(name: String, withTransitions: Boolean, offset: NodePos = NodePos(30f, 30f)): String {
        val original = asset.states.firstOrNull { it.name == name } ?: ControllerProblem.UNKNOWN_STATE.refuse(name)
        val copyName = freeStateName(name)
        edit {
            val pos = layout[name]?.let { NodePos(it.x + offset.x, it.y + offset.y) }
            val extra = if (!withTransitions) emptyList() else transitions.flatMap { t ->
                when {
                    t.from == name && t.to == name -> listOf(t.copy(from = copyName, to = copyName))
                    t.from == name -> listOf(t.copy(from = copyName))
                    t.to == name -> listOf(t.copy(to = copyName))
                    else -> emptyList()
                }
            }
            copy(
                states = states + original.copy(name = copyName),
                transitions = transitions.map { if (withTransitions && name in it.exceptFrom) it.copy(exceptFrom = it.exceptFrom + copyName) else it } + extra,
                layout = if (pos != null) layout + (copyName to pos) else layout,
            )
        }
        return copyName
    }

    fun freeStateName(base: String): String {
        val clean = base.trim().ifEmpty { "New State" }
        val taken = asset.states.map { it.name }.toSet()
        if (clean !in taken) return clean
        val stem = clean.replace(Regex(""" \d+$"""), "")
        var n = 2
        while ("$stem $n" in taken) n++
        return "$stem $n"
    }

    /** Names that are taken get a free name; returns the old -> new names. */
    fun pasteStates(states: List<StateDef>, transitions: List<TransitionDef>, positions: Map<String, NodePos>, offset: NodePos): Map<String, String> {
        val renames = LinkedHashMap<String, String>()
        for (s in states) {
            val name = freeStateName(s.name)
            renames[s.name] = name
            edit {
                copy(
                    states = this.states + s.copy(name = name),
                    layout = positions[s.name]?.let { layout + (name to NodePos(it.x + offset.x, it.y + offset.y)) } ?: layout,
                )
            }
        }
        val copied = transitions.filter { it.from != null && it.from in renames && it.to in renames }
            .map { it.copy(from = renames[it.from], to = renames.getValue(it.to), exceptFrom = emptyList()) }
        if (copied.isNotEmpty()) edit { copy(transitions = this.transitions + copied) }
        return renames
    }

    /** Declaring an inferred (used but undeclared) name keeps its uses. */
    fun addParameter(def: ParameterDef) = edit {
        requireController(def.name.isNotBlank(), ControllerProblem.PARAMETER_NAME_BLANK)
        requireController(parameters.none { it.name == def.name }, ControllerProblem.PARAMETER_NAME_TAKEN, def.name)
        copy(parameters = parameters + def)
    }

    fun updateParameter(name: String, change: (ParameterDef) -> ParameterDef) = edit {
        val current = parameters.firstOrNull { it.name == name }
            ?: ControllerParameters.effective(this).firstOrNull { it.name == name }
            ?: ControllerProblem.UNKNOWN_PARAMETER.refuse(name)
        val next = change(current)
        requireController(next.name == name, ControllerProblem.PARAMETER_NAME_CHANGED, name)
        copy(parameters = if (parameters.any { it.name == name }) parameters.map { if (it.name == name) next else it } else parameters + next)
    }

    /** Also every condition and every blend tree axis. */
    fun renameParameter(old: String, new: String) = edit {
        requireController(new.isNotBlank(), ControllerProblem.PARAMETER_NAME_BLANK)
        val known = ControllerParameters.effective(this).map { it.name }
        requireController(old in known, ControllerProblem.UNKNOWN_PARAMETER, old)
        requireController(new == old || new !in known, ControllerProblem.PARAMETER_NAME_TAKEN, new)
        fun renamed(list: List<TransitionDef>) =
            list.map { t -> t.copy(conditions = t.conditions.map { if (it.parameter == old) it.copy(parameter = new) else it }) }
        copy(
            parameters = parameters.map { if (it.name == old) it.copy(name = new) else it },
            transitions = renamed(transitions),
            motions = motions.mapValues { (_, m) -> ControllerParameters.renameIn(m, old, new) },
            tilts = tilts.map { if (it.parameter == old) it.copy(parameter = new) else it },
            layers = layers.map { it.copy(transitions = renamed(it.transitions)) },
            turnAround = turnAround?.let { if (it.parameter == old) it.copy(parameter = new) else it },
        )
    }

    /** Refused while a condition or blend tree reads it. */
    fun removeParameter(name: String) = edit {
        val used = ControllerParameters.usages(this, name)
        requireController(used.isEmpty(), ControllerProblem.PARAMETER_USED, name, used)
        requireController(parameters.any { it.name == name }, ControllerProblem.UNKNOWN_PARAMETER, name)
        copy(parameters = parameters.filter { it.name != name })
    }

    /**
     * The skater convention: fires when the bool named after [to] is on (`Animator.play("to")`), declaring that bool
     * when missing. Returns the transition's index.
     */
    fun addRequestTransition(from: String?, to: String): Int {
        edit {
            val declare = parameters.none { it.name == to } && ControllerParameters.effective(this).none { it.name == to }
            copy(
                parameters = if (declare) parameters + ParameterDef(to, ParameterType.BOOL) else parameters,
                transitions = transitions + TransitionDef(from, to, listOf(TransitionCondition(to, ConditionOp.TRUE))),
            )
        }
        return asset.transitions.lastIndex
    }

    fun addClipFile(path: String) = edit { if (path in clips) this else copy(clips = clips + path) }

    fun addTransition(transition: TransitionDef) = edit { copy(transitions = transitions + transition) }

    fun updateTransition(index: Int, change: (TransitionDef) -> TransitionDef) = edit {
        requireController(index in transitions.indices, ControllerProblem.UNKNOWN_TRANSITION, index)
        copy(transitions = transitions.mapIndexed { i, t -> if (i == index) change(t) else t })
    }

    fun removeTransition(index: Int) = edit {
        requireController(index in transitions.indices, ControllerProblem.UNKNOWN_TRANSITION, index)
        copy(transitions = transitions.filterIndexed { i, _ -> i != index })
    }

    /** Evaluation order is list order, so this sets priority. */
    fun moveTransition(from: Int, to: Int) = edit {
        for (index in listOf(from, to)) {
            requireController(index in transitions.indices, ControllerProblem.UNKNOWN_TRANSITION, index)
        }
        copy(transitions = transitions.toMutableList().also { it.add(to, it.removeAt(from)) })
    }

    fun addEvent(state: String, event: AnimEventDef) = updateState(state) { it.copy(events = (it.events + event).sortedBy { e -> e.time }) }

    fun removeEvent(state: String, index: Int) = updateState(state) {
        requireController(index in it.events.indices, ControllerProblem.UNKNOWN_EVENT, state, index)
        it.copy(events = it.events.filterIndexed { i, _ -> i != index })
    }

    fun setIkWeight(state: String, chain: String, weight: Float) = updateState(state) {
        requireController(chain.isNotBlank(), ControllerProblem.IK_CHAIN_BLANK)
        it.copy(ik = it.ik + (chain to weight.coerceIn(0f, 1f)))
    }

    fun renameIkWeight(state: String, old: String, new: String) = updateState(state) {
        requireController(old in it.ik, ControllerProblem.UNKNOWN_IK_WEIGHT, state, old)
        requireController(new.isNotBlank(), ControllerProblem.IK_CHAIN_BLANK)
        requireController(new == old || new !in it.ik, ControllerProblem.IK_WEIGHT_TAKEN, state, new)
        it.copy(ik = it.ik.entries.associate { (k, v) -> (if (k == old) new else k) to v })
    }

    /** The chain goes back to weight 1 there. */
    fun removeIkWeight(state: String, chain: String) = updateState(state) {
        requireController(chain in it.ik, ControllerProblem.UNKNOWN_IK_WEIGHT, state, chain)
        it.copy(ik = it.ik - chain)
    }

    fun setMotion(key: String, def: MotionDef) = edit { copy(motions = motions + (key to def)) }

    /** Refuses while a state still points at it. */
    fun removeMotion(key: String) = edit {
        states.firstOrNull { it.motion == key }?.let { ControllerProblem.MOTION_USED.refuse(key, it.name) }
        copy(motions = motions - key)
    }

    fun renameMotion(old: String, new: String) = edit {
        requireController(old in motions, ControllerProblem.UNKNOWN_MOTION, old)
        requireController(new.isNotBlank(), ControllerProblem.MOTION_NAME_BLANK)
        requireController(new == old || new !in motions, ControllerProblem.MOTION_NAME_TAKEN, new)
        copy(
            motions = motions.entries.associate { (k, v) -> (if (k == old) new else k) to v },
            states = states.map { if (it.motion == old) it.copy(motion = new) else it },
        )
    }

    fun <T : MotionDef> updateMotion(key: String, type: Class<T>, change: (T) -> MotionDef) = edit {
        val current = motions[key] ?: ControllerProblem.UNKNOWN_MOTION.refuse(key)
        requireController(type.isInstance(current), ControllerProblem.MOTION_OF_OTHER_KIND, key)
        @Suppress("UNCHECKED_CAST")
        copy(motions = motions + (key to change(current as T)))
    }
}
