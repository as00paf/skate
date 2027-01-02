package com.pafoid.skate.engine.animation.graph

import com.pafoid.skate.engine.animation.procedural.ProceduralClipDef
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.engineJson
import kotlinx.serialization.Serializable
import java.io.File
import kotlin.math.abs

const val CONTROLLER_FORMAT_VERSION = 1

const val HUMANOID_CONTROLLER = "engine:Animations/humanoid.controller.json"

const val ANY_STATE_NODE = "@any"

fun animationControllerFromJson(text: String): AnimationControllerAsset =
    engineJson.decodeFromString(AnimationControllerAsset.serializer(), text)

enum class ConditionOp { GREATER, LESS, EQUALS, TRUE, FALSE, TRIGGER }

@Serializable
data class TransitionCondition(
    val parameter: String,
    val op: ConditionOp,
    val threshold: Float = 0f,
) {
    fun test(p: AnimParameters): Boolean = when (op) {
        ConditionOp.GREATER -> p.getFloat(parameter) > threshold
        ConditionOp.LESS -> p.getFloat(parameter) < threshold
        ConditionOp.EQUALS -> abs(p.getFloat(parameter) - threshold) < 1e-4f
        ConditionOp.TRUE -> p.getBool(parameter)
        ConditionOp.FALSE -> !p.getBool(parameter)
        ConditionOp.TRIGGER -> p.hasTrigger(parameter)
    }
}

/** [from] == null means "any state" except [exceptFrom]. [exitTime] is normalized. */
@Serializable
data class TransitionDef(
    val from: String?,
    val to: String,
    val conditions: List<TransitionCondition> = emptyList(),
    val duration: Float = 0.2f,
    val hasExitTime: Boolean = false,
    val exitTime: Float = 1f,
    val exceptFrom: List<String> = emptyList(),
)

/** Bools store their default as 0/1; triggers have none. */
enum class ParameterType { FLOAT, BOOL, TRIGGER }

@Serializable
data class ParameterDef(val name: String, val type: ParameterType, val default: Float = 0f)

/** Canvas units; the runtime ignores it. */
@Serializable
data class NodePos(val x: Float, val y: Float)

/** [time] is normalized, 0..1. */
@Serializable
data class AnimEventDef(val time: Float, val name: String)

@Serializable
data class StateDef(
    val name: String,
    /** Empty: no clip yet, the state plays the rest pose. */
    val motion: String,
    val speed: Float = 1f,
    val loop: Boolean = true,
    val events: List<AnimEventDef> = emptyList(),
    /**
     * Chains not listed keep weight 1. The weight crossfades with the state and multiplies the chain's own weight and its
     * gameplay goal weight.
     */
    val ik: Map<String, Float> = emptyMap(),
    /**
     * Also when the Animator's root motion is off: for clips with baked movement (a climb, a dive) that gameplay already
     * gives the body. Pitch and roll stay.
     */
    val pinRoot: Boolean = false,
    /**
     * A bool parameter: while it is on, the state plays with left and right swapped, the mount included. Empty: never.
     */
    val mirrorBy: String = "",
) {
    fun ikWeight(chain: String): Float = ik[chain]?.coerceIn(0f, 1f) ?: 1f
}

@Serializable
data class AnimationControllerAsset(
    val name: String,
    val defaultState: String,
    val states: List<StateDef>,
    val transitions: List<TransitionDef> = emptyList(),
    /** A state's `motion` key resolves here first, then to a clip name. */
    val motions: Map<String, MotionDef> = emptyMap(),
    /** A real clip with the same name on the animator replaces the procedural one. */
    val poses: Map<String, ProceduralClipDef> = emptyMap(),
    val clipFits: Map<String, ClipFitDef> = emptyMap(),
    /** Files without one read as 1. */
    val version: Int = CONTROLLER_FORMAT_VERSION,
    /** Optional: undeclared names still work (0 / off). */
    val parameters: List<ParameterDef> = emptyList(),
    /** Editor only. */
    val layout: Map<String, NodePos> = emptyMap(),
    /**
     * Project clips by GUID ([withClipReferences]); a project-relative path or an `engine:` reference also loads. A
     * clip with the same name already on the Animator wins.
     */
    val clips: List<String> = emptyList(),
    val tilts: List<BoneTiltDef> = emptyList(),
    val layers: List<LayerDef> = emptyList(),
    /** Null: the character only goes the way its clips face. */
    val turnAround: TurnAroundDef? = null,
) {
    init {
        requireController(states.any { it.name == defaultState }, ControllerProblem.UNKNOWN_DEFAULT_STATE, defaultState)
        val names = states.map { it.name }
        names.firstRepeated()?.let { ControllerProblem.STATE_NAME_TAKEN.refuse(it) }
        requireController(names.none { it.isBlank() }, ControllerProblem.STATE_NAME_BLANK)
        parameters.map { it.name }.firstRepeated()?.let { ControllerProblem.PARAMETER_NAME_TAKEN.refuse(it) }
        layers.map { it.name }.firstRepeated()?.let { ControllerProblem.LAYER_NAME_TAKEN.refuse(it) }
        transitions.firstUnknownState(names.toSet())?.let { ControllerProblem.TRANSITION_STATE_UNKNOWN.refuse(it) }
    }

    /** As saved: each listed project clip by its GUID, so renaming or moving it keeps the controller working. */
    fun withClipReferences(projectRoot: File?): AnimationControllerAsset =
        copy(clips = clips.map { AssetPaths.projectReference(it, projectRoot) }.distinct())

    fun issues(availableClips: Set<String>): List<String> {
        val problems = mutableListOf<String>()
        val clips = availableClips + poses.keys
        (clipFits.keys - availableClips).forEach { problems += "Clip fit '$it' names an unknown clip" }
        for ((key, def) in motions) {
            (def.clipNames() - clips).forEach { problems += "Motion '$key' uses unknown clip '$it'" }
        }
        for (state in states) {
            if (state.motion.isNotEmpty() && state.motion !in motions && state.motion !in clips) problems += "State '${state.name}' uses unknown motion '${state.motion}'"
            state.events.filter { it.time !in 0f..1f }.forEach { problems += "State '${state.name}' event '${it.name}' time ${it.time} is outside 0..1" }
        }
        tilts.flatMap { it.states }.filter { it !in states.map { s -> s.name } }.forEach { problems += "Tilt uses unknown state '$it'" }
        turnAround?.let { it.turning + it.keeping + it.holding }.orEmpty()
            .filter { name -> states.none { it.name == name } }
            .forEach { problems += "Turn around uses unknown state '$it'" }
        for (layer in layers) {
            for (state in layer.states) {
                if (state.motion.isNotEmpty() && state.motion !in motions && state.motion !in clips) problems += "Layer '${layer.name}' state '${state.name}' uses unknown motion '${state.motion}'"
                state.events.filter { it.time !in 0f..1f }.forEach { problems += "Layer '${layer.name}' state '${state.name}' event '${it.name}' time ${it.time} is outside 0..1" }
            }
            if (layer.weight !in 0f..1f) problems += "Layer '${layer.name}' weight ${layer.weight} is outside 0..1"
        }
        return problems
    }

    /** Shown in the Animator window; the controller still runs. */
    fun warnings(): List<String> {
        val out = mutableListOf<String>()
        states.filter { it.motion.isEmpty() }.forEach { out += "State '${it.name}' has no clip: it plays the rest pose" }
        for (s in states) for ((chain, w) in s.ik) {
            if (chain.isBlank() || w !in 0f..1f) out += "State '${s.name}' IK weight '$chain' = $w: needs a chain name and a weight in 0..1 (clamped)"
        }
        val declared = parameters.associateBy { it.name }
        for (t in transitions) for (c in t.conditions) {
            val p = declared[c.parameter]
            if (p == null) {
                if (parameters.isNotEmpty()) out += "Transition ${t.from ?: "Any State"} -> ${t.to} uses undeclared parameter '${c.parameter}'"
            } else if (c.op !in ControllerParameters.operatorsFor(p.type)) {
                out += "Transition ${t.from ?: "Any State"} -> ${t.to}: '${c.parameter}' is a ${p.type.name.lowercase()}, '${c.op.name.lowercase()}' does not apply"
            }
        }
        return out
    }

    fun toJson(): String = engineJson.encodeToString(serializer(), this)
}
