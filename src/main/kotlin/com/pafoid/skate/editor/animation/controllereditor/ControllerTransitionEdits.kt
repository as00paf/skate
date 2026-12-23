package com.pafoid.skate.editor.animation.controllereditor

import com.pafoid.skate.editor.commands.animation.ControllerAction
import com.pafoid.skate.engine.animation.graph.ANY_STATE_NODE
import com.pafoid.skate.engine.animation.graph.ConditionOp
import com.pafoid.skate.engine.animation.graph.ControllerParameters
import com.pafoid.skate.engine.animation.graph.ParameterDef
import com.pafoid.skate.engine.animation.graph.ParameterType
import com.pafoid.skate.engine.animation.graph.TransitionCondition
import com.pafoid.skate.engine.animation.graph.TransitionDef

fun conditionOperatorsFor(type: ParameterType?): List<ConditionOp> =
    type?.let(ControllerParameters::operatorsFor) ?: ConditionOp.entries

class ControllerTransitionEdits(private val controller: AnimatorWindowController) {

    var connectFrom: String? = null; private set

    fun startConnect(from: String) { if (controller.document?.readOnly == false) connectFrom = from }
    fun cancelConnect() { connectFrom = null }

    fun connectTo(to: String): Int? {
        val from = connectFrom ?: return null
        connectFrom = null
        if (to == ANY_STATE_NODE || to == from) return null
        val source = if (from == ANY_STATE_NODE) null else from
        val ok = controller.edit(ControllerAction.ADD_TRANSITION) { it.addTransition(TransitionDef(source, to, hasExitTime = source != null)) }
        return if (ok) controller.asset?.transitions?.lastIndex?.also { controller.selectTransition(it) } else null
    }

    fun addRequest(from: String, to: String): Int? {
        var index: Int? = null
        controller.edit(ControllerAction.ADD_TRANSITION) { index = it.addRequestTransition(if (from == ANY_STATE_NODE) null else from, to) }
        index?.let { controller.selectTransition(it) }
        return index
    }

    fun update(index: Int, change: (TransitionDef) -> TransitionDef) =
        controller.edit(ControllerAction.SET_TRANSITION) { it.updateTransition(index, change) }

    fun move(index: Int, direction: Int): Boolean {
        val a = controller.asset ?: return false
        val source = a.transitions.getOrNull(index)?.from
        val siblings = a.transitions.indices.filter { a.transitions[it].from == source }
        val pos = siblings.indexOf(index)
        val target = siblings.getOrNull(pos + direction) ?: return false
        val ok = controller.edit(ControllerAction.MOVE_TRANSITION) { it.moveTransition(index, target) }
        if (ok && controller.selectedTransition == index) controller.selectedTransition = target
        return ok
    }

    fun remove(index: Int): Boolean {
        val ok = controller.edit(ControllerAction.REMOVE_TRANSITION) { it.removeTransition(index) }
        if (ok) controller.selectedTransition = null
        return ok
    }

    fun from(node: String): List<Int> {
        val a = controller.asset ?: return emptyList()
        val source = if (node == ANY_STATE_NODE) null else node
        return a.transitions.indices.filter { a.transitions[it].from == source }
    }

    fun addCondition(index: Int): Boolean {
        val a = controller.asset ?: return false
        val t = a.transitions.getOrNull(index) ?: return false
        val params = controller.parameters()
        return controller.edit(ControllerAction.SET_TRANSITION) { e ->
            val p = params.firstOrNull() ?: ParameterDef(t.to, ParameterType.BOOL).also { e.addParameter(it) }
            e.updateTransition(index) { it.copy(conditions = it.conditions + TransitionCondition(p.name, ControllerParameters.operatorsFor(p.type).first())) }
        }
    }

    fun removeCondition(index: Int, condition: Int) = controller.edit(ControllerAction.SET_TRANSITION) { e ->
        e.updateTransition(index) { t -> t.copy(conditions = t.conditions.filterIndexed { i, _ -> i != condition }) }
    }

    fun setCondition(index: Int, condition: Int, value: TransitionCondition) = controller.edit(ControllerAction.SET_TRANSITION) { e ->
        val type = controller.parameters().firstOrNull { it.name == value.parameter }?.type
        val fitted = if (type != null && value.op !in ControllerParameters.operatorsFor(type)) value.copy(op = ControllerParameters.operatorsFor(type).first()) else value
        e.updateTransition(index) { t -> t.copy(conditions = t.conditions.mapIndexed { i, c -> if (i == condition) fitted else c }) }
    }
}
