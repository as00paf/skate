package com.pafoid.skate.engine.animation.graph

object ControllerParameters {

    fun operatorsFor(type: ParameterType): List<ConditionOp> = when (type) {
        ParameterType.FLOAT -> listOf(ConditionOp.GREATER, ConditionOp.LESS, ConditionOp.EQUALS)
        ParameterType.BOOL -> listOf(ConditionOp.TRUE, ConditionOp.FALSE)
        ParameterType.TRIGGER -> listOf(ConditionOp.TRIGGER)
    }

    /** For an undeclared parameter. */
    fun typeOf(op: ConditionOp): ParameterType = when (op) {
        ConditionOp.TRUE, ConditionOp.FALSE -> ParameterType.BOOL
        ConditionOp.TRIGGER -> ParameterType.TRIGGER
        else -> ParameterType.FLOAT
    }

    /** Undeclared ones are inferred: a bool for `TRUE`/`FALSE`, a trigger for `TRIGGER`, a float otherwise. */
    fun effective(asset: AnimationControllerAsset): List<ParameterDef> {
        val declared = asset.parameters.map { it.name }.toSet()
        val inferred = LinkedHashMap<String, ParameterType>()
        for (t in allTransitions(asset)) for (c in t.conditions) {
            if (c.parameter !in declared) inferred.putIfAbsent(c.parameter, typeOf(c.op))
        }
        asset.motions.values.forEach { m -> blendParameters(m).filter { it !in declared }.forEach { inferred.putIfAbsent(it, ParameterType.FLOAT) } }
        asset.tilts.filter { it.parameter !in declared }.forEach { inferred.putIfAbsent(it.parameter, ParameterType.FLOAT) }
        asset.turnAround?.parameter?.takeIf { it !in declared }?.let { inferred.putIfAbsent(it, ParameterType.FLOAT) }
        return asset.parameters + inferred.map { (name, type) -> ParameterDef(name, type) }
    }

    fun usages(asset: AnimationControllerAsset, name: String): List<ParameterUsage> {
        val out = mutableListOf<ParameterUsage>()
        asset.transitions.filter { t -> t.conditions.any { it.parameter == name } }
            .forEach { out += ParameterUsage.Transition(null, it.from, it.to) }
        asset.motions.filter { (_, m) -> name in blendParameters(m) }
            .forEach { out += ParameterUsage.BlendTree(it.key) }
        asset.tilts.filter { it.parameter == name }.forEach { out += ParameterUsage.Tilt(it.bone) }
        asset.turnAround?.takeIf { it.parameter == name }?.let { out += ParameterUsage.Tilt(it.bone) }
        for (layer in asset.layers) layer.transitions
            .filter { t -> t.conditions.any { it.parameter == name } }
            .forEach { out += ParameterUsage.Transition(layer.name, it.from, it.to) }
        return out
    }

    /** Triggers start unset. */
    fun seed(asset: AnimationControllerAsset, into: AnimParameters) {
        for (p in asset.parameters) when (p.type) {
            ParameterType.FLOAT -> into.setFloat(p.name, p.default)
            ParameterType.BOOL -> into.setBool(p.name, p.default != 0f)
            ParameterType.TRIGGER -> Unit
        }
    }

    private fun allTransitions(asset: AnimationControllerAsset): List<TransitionDef> =
        asset.transitions + asset.layers.flatMap { it.transitions }

    internal fun blendParameters(def: MotionDef): Set<String> = when (def) {
        is ClipRef -> emptySet()
        is Blend1DDef -> setOf(def.parameter) + def.children.flatMap { blendParameters(it.motion) }
        is Blend2DDef -> setOf(def.parameterX, def.parameterY) + def.children.flatMap { blendParameters(it.motion) }
    }

    internal fun renameIn(def: MotionDef, old: String, new: String): MotionDef = when (def) {
        is ClipRef -> def
        is Blend1DDef -> def.copy(
            parameter = if (def.parameter == old) new else def.parameter,
            children = def.children.map { it.copy(motion = renameIn(it.motion, old, new)) },
        )
        is Blend2DDef -> def.copy(
            parameterX = if (def.parameterX == old) new else def.parameterX,
            parameterY = if (def.parameterY == old) new else def.parameterY,
            children = def.children.map { it.copy(motion = renameIn(it.motion, old, new)) },
        )
    }
}
