package com.pafoid.skate.engine.animation.graph

import com.pafoid.skate.engine.animation.RootBone
import com.pafoid.skate.engine.animation.RootDelta
import com.pafoid.skate.engine.animation.RootMotion
import com.pafoid.skate.engine.animation.RootMotionSettings
import kotlin.math.ceil
import kotlin.math.floor

/** Unrolled when [loop]. */
data class LeadSpan(val state: String, val motion: Motion, val from: Float, val to: Float, val loop: Boolean)

data class FiredEvent(val state: String, val name: String)

/** Pure. Interrupting a fade freezes the currently blended pose as the new fade source. */
class AnimationStateMachine(
    private val asset: AnimationControllerAsset,
    motions: Map<String, Motion>,
    boneCount: Int,
    val parameters: AnimParameters = AnimParameters(),
    /** Null or missing: the layer's whole body. */
    layerMasks: List<BoneMask?> = emptyList(),
    // ADDITIVE layer: its states give their movement from their clip's first frame.
    private val additive: Boolean = false,
    // The layer weight fades its "off" states, so a fade to or from one shows the other side only.
    private val offStates: Set<String> = emptySet(),
) {
    // States without a clip play the rest pose unless the caller supplied one for "".
    private val motions: Map<String, Motion> =
        if (asset.states.any { it.motion.isEmpty() } && "" !in motions) motions + ("" to RestMotion()) else motions
    private val states = asset.states.associateBy { it.name }
    val pose = Pose(boneCount)
    private val fromPose = Pose(boneCount)
    private val toPose = Pose(boneCount)
    private val frozen = Pose(boneCount)
    private val reference = Pose(boneCount)
    // The pose before the layers, the source of an interrupted fade.
    private val basePose = Pose(boneCount)

    val layers: List<AnimationStateMachine> = asset.layers.map {
        AnimationStateMachine(it.asController(), motions, boneCount, parameters, additive = it.blend == LayerBlend.ADDITIVE, offStates = it.offStates)
    }
    private val layerMasks: List<BoneMask?> = asset.layers.indices.map { layerMasks.getOrNull(it) }

    // An OVERRIDE layer without a mask covers the whole body.
    private val wholeBody: BoneMask by lazy { BoneMask.all(boneCount) }
    private val layerOff: List<Set<String>> = asset.layers.map { it.offStates }

    fun layerWeight(layer: Int): Float =
        asset.layers[layer].weight.coerceIn(0f, 1f) * (1f - layers[layer].stateWeight(layerOff[layer]))

    var currentState: String = asset.defaultState
        private set
    var normalizedTime = 0f
        private set
    var nextState: String? = null
        private set
    private var nextTime = 0f
    private var fadeElapsed = 0f
    private var fadeDuration = 0f
    private var fadeFromFrozen = false
    private var frozenIk: Map<String, Float>? = null
    private val ikChains: Set<String> = asset.states.flatMapTo(HashSet()) { it.ik.keys } +
        asset.states.flatMap { this.motions[it.motion]?.ikCurveChains.orEmpty() }

    // Unwrapped progress of the transition source this update, so exit times still fire when a loop wraps.
    private var sourceProgress = 0f

    val isTransitioning get() = nextState != null

    /** Progress of the running crossfade, 0..1 (0 when none). Read by the Animator window in play mode. */
    val fadeProgress: Float get() = if (nextState == null || fadeDuration <= 0f) 0f else (fadeElapsed / fadeDuration).coerceIn(0f, 1f)

    val controller: AnimationControllerAsset get() = asset

    /**
     * Crossfaded linearly toward the next state's over the transition, like the pose. An interrupted fade starts from the
     * weight that was on screen.
     */
    fun ikWeight(chain: String): Float {
        val ns = nextState ?: return weightIn(currentState, chain, normalizedTime)
        val from = frozenIk?.let { it[chain] ?: 1f } ?: weightIn(currentState, chain, normalizedTime)
        val t = if (fadeDuration <= 0f) 1f else (fadeElapsed / fadeDuration).coerceIn(0f, 1f)
        return from + (weightIn(ns, chain, nextTime) - from) * t
    }

    private fun weightIn(state: String, chain: String, time: Float): Float {
        val def = states.getValue(state)
        val curve = motions.getValue(def.motion).ikWeight(chain, parameters, time) ?: 1f
        return def.ikWeight(chain) * curve
    }

    /** Ramps linearly over a crossfade between one of [names] and another state. Empty [names]: 1. */
    fun stateWeight(names: Collection<String>): Float {
        if (names.isEmpty()) return 1f
        val from = if (currentState in names) 1f else 0f
        val ns = nextState ?: return from
        val t = if (fadeDuration <= 0f) 1f else (fadeElapsed / fadeDuration).coerceIn(0f, 1f)
        return from + ((if (ns in names) 1f else 0f) - from) * t
    }

    fun motionOf(state: String): Motion = motions.getValue(states.getValue(state).motion)

    /** Seconds by target state name, replacing the asset's transition durations; gameplay tunes blend times there. */
    val blendOverrides: MutableMap<String, Float> = HashMap()

    /** Playback rate by state name, on top of the state's own speed (a walk matched to the speed it moves at). */
    val playbackRates: MutableMap<String, Float> = HashMap()

    /** Null (the default) leaves [rootDelta] at zero. */
    var rootMotion: Pair<RootBone, RootMotionSettings>? = null

    /** Null: they are not pinned. */
    var pinRoot: RootBone? = null

    val rootDelta = RootDelta()

    /** The next state during a fade, else the current one; its span is unrolled when it loops. */
    var leadSpan: LeadSpan? = null
        private set
    private val rootPart = RootDelta()

    // Unrolled: loops not wrapped, one-shots clamped.
    private var advancedTo = 0f

    val firedEvents = mutableListOf<FiredEvent>()

    init {
        asset.states.forEach { require(it.motion in this.motions) { "No motion '${it.motion}' for state '${it.name}'" } }
        ControllerParameters.seed(asset, parameters)
        evaluate()
    }

    /** Without a crossfade; parameters are kept. */
    fun reset() {
        currentState = asset.defaultState
        normalizedTime = 0f
        nextState = null
        nextTime = 0f
        fadeElapsed = 0f
        fadeDuration = 0f
        fadeFromFrozen = false
        frozenIk = null
        sourceProgress = 0f
        firedEvents.clear()
        rootDelta.clear()
        layers.forEach { it.reset() }
        evaluate()
    }

    fun update(dt: Float) {
        firedEvents.clear()
        rootDelta.clear()
        leadSpan = null
        val root = rootMotion
        val fromState = currentState
        val fromTime = normalizedTime
        val frozenSource = fadeFromFrozen
        normalizedTime = advance(states.getValue(currentState), normalizedTime, dt)
        val fromReached = advancedTo

        nextState?.let { ns ->
            val nextFrom = nextTime
            nextTime = advance(states.getValue(ns), nextTime, dt)
            fadeElapsed += dt
            if (root != null) {
                leadSpan = LeadSpan(ns, motionOf(ns), nextFrom, advancedTo, states.getValue(ns).loop)
                val w = if (fadeDuration <= 0f) 1f else (fadeElapsed / fadeDuration).coerceIn(0f, 1f)
                if (!frozenSource) rootDelta.addScaled(stateRoot(fromState, fromTime, fromReached, root), 1f - w)
                rootDelta.addScaled(stateRoot(ns, nextFrom, advancedTo, root), w)
            }
            if (fadeElapsed >= fadeDuration) completeTransition()
        } ?: root?.let {
            rootDelta.set(stateRoot(fromState, fromTime, fromReached, it))
            leadSpan = LeadSpan(fromState, motionOf(fromState), fromTime, fromReached, states.getValue(fromState).loop)
        }

        findTransition()?.let { startTransition(it) }
        for (layer in layers) {
            layer.update(dt)
            firedEvents += layer.firedEvents
        }
        evaluate()
    }

    private fun advance(state: StateDef, t: Float, dt: Float): Float {
        val dur = motions.getValue(state.motion).duration(parameters)
        advancedTo = t
        if (dur <= 0f) return t
        val raw = t + dt * state.speed * (playbackRates[state.name] ?: 1f) / dur
        sourceProgress = raw
        fire(state, t, raw)
        advancedTo = if (state.loop) raw else raw.coerceIn(0f, 1f)
        return if (state.loop) raw - floor(raw) else raw.coerceIn(0f, 1f)
    }

    private fun stateRoot(state: String, from: Float, to: Float, root: Pair<RootBone, RootMotionSettings>): RootDelta {
        val def = states.getValue(state)
        return motions.getValue(def.motion).rootMotion(parameters, from, to, def.loop, root.first, root.second, rootPart)
    }

    // The unrolled range [from, to) may span several cycles.
    private fun fire(state: StateDef, from: Float, to: Float) {
        for (e in state.events) {
            var k = ceil(from - e.time).toInt()
            while (true) {
                val at = k + e.time
                if (at >= to) break
                if (at >= from && (state.loop || at <= 1f)) firedEvents.add(FiredEvent(state.name, e.name))
                if (!state.loop) break
                k++
            }
        }
    }

    private fun findTransition(): TransitionDef? {
        val source = nextState ?: currentState
        val t = maxOf(sourceProgress, if (nextState != null) nextTime else normalizedTime)
        for (tr in asset.transitions) {
            if (tr.from != null && tr.from != source) continue
            if (tr.from == null && source in tr.exceptFrom) continue
            if (tr.to == source) continue
            if (tr.conditions.isEmpty() && !tr.hasExitTime) continue
            if (tr.hasExitTime && t < tr.exitTime) continue
            if (!tr.conditions.all { it.test(parameters) }) continue
            return tr
        }
        return null
    }

    private fun startTransition(tr: TransitionDef) {
        tr.conditions.filter { it.op == ConditionOp.TRIGGER }.forEach { parameters.consumeTrigger(it.parameter) }
        if (nextState != null) {
            // Interrupted mid-fade: what is on screen becomes the fade source, so there is no pop.
            frozen.set(basePose)
            fadeFromFrozen = true
            frozenIk = ikChains.associateWith(::ikWeight)
        } else {
            fadeFromFrozen = false
            frozenIk = null
        }
        nextState = tr.to
        nextTime = 0f
        fadeElapsed = 0f
        fadeDuration = blendOverrides[tr.to] ?: tr.duration
        if (fadeDuration <= 0f) completeTransition()
    }

    private fun completeTransition() {
        currentState = nextState ?: return
        normalizedTime = nextTime
        nextState = null
        fadeFromFrozen = false
        frozenIk = null
    }

    private fun evaluate() {
        val ns = nextState
        if (ns == null) {
            evaluateState(currentState, normalizedTime, pose)
            applyLayers()
            return
        }
        if (ns in offStates) {
            if (fadeFromFrozen) pose.set(frozen) else evaluateState(currentState, normalizedTime, pose)
        } else if (currentState in offStates && !fadeFromFrozen) {
            evaluateState(ns, nextTime, pose)
        } else {
            if (fadeFromFrozen) fromPose.set(frozen)
            else evaluateState(currentState, normalizedTime, fromPose)
            evaluateState(ns, nextTime, toPose)
            blendPoses(fromPose, toPose, fadeElapsed / fadeDuration, pose)
        }
        applyLayers()
    }

    private fun applyLayers() {
        basePose.set(pose)
        for ((i, layer) in layers.withIndex()) {
            val w = layerWeight(i)
            if (w <= 0f) continue
            if (asset.layers[i].blend == LayerBlend.ADDITIVE) {
                addPoseMasked(pose, layer.pose, w, layerMasks[i], pose)
            } else {
                blendPosesMasked(pose, layer.pose, w, layerMasks[i] ?: wholeBody, pose)
            }
        }
    }

    private fun evaluateState(state: String, time: Float, out: Pose) {
        val def = states.getValue(state)
        val motion = motions.getValue(def.motion)
        motion.evaluate(parameters, time, out)
        if (def.pinRoot) pinRoot?.let { RootMotion.pin(out, it, PINNED) }
        if (additive) {
            motion.evaluate(parameters, 0f, reference)
            if (def.pinRoot) pinRoot?.let { RootMotion.pin(reference, it, PINNED) }
            additiveDelta(reference, out, out)
        }
    }

    private companion object {
        val PINNED = RootMotionSettings(enabled = true, vertical = true, yaw = false)
    }
}
