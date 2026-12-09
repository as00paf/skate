package com.pafoid.skate.engine.animation.graph

import com.pafoid.skate.engine.animation.RootBone
import com.pafoid.skate.engine.animation.RootDelta
import com.pafoid.skate.engine.animation.RootMotion
import com.pafoid.skate.engine.animation.RootMotionSettings
import kotlin.math.ceil
import kotlin.math.floor

/** A state's normalized span over one update: [from] to [to], unrolled when [loop]. */
data class LeadSpan(val state: String, val motion: Motion, val from: Float, val to: Float, val loop: Boolean)

/** An [AnimEventDef] that was crossed; [state] is the state that owns it. */
data class FiredEvent(val state: String, val name: String)

/**
 * Runtime instance of an [AnimationControllerAsset]. Pure: advance with [update], read [pose].
 * Crossfades are weight based; interrupting a fade freezes the currently blended pose as the new fade source.
 */
class AnimationStateMachine(
    private val asset: AnimationControllerAsset,
    motions: Map<String, Motion>,
    boneCount: Int,
    val parameters: AnimParameters = AnimParameters(),
    /** Each [AnimationControllerAsset.layers] entry's bone mask, by index; null or missing: the layer's whole body. */
    layerMasks: List<BoneMask?> = emptyList(),
    // A layer's machine of an ADDITIVE layer: its states give their movement from their clip's first frame.
    private val additive: Boolean = false,
    // A layer's "off" states: the layer weight fades it, so a fade to or from one shows the other side only.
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

    /** The machines of the asset's layers (ANI-57), in order; they share [parameters]. */
    val layers: List<AnimationStateMachine> = asset.layers.map {
        AnimationStateMachine(it.asController(), motions, boneCount, parameters, additive = it.blend == LayerBlend.ADDITIVE, offStates = it.offStates)
    }
    private val layerMasks: List<BoneMask?> = asset.layers.indices.map { layerMasks.getOrNull(it) }
    private val layerOff: List<Set<String>> = asset.layers.map { it.offStates }

    /** The weight [layer] (index into [layers]) is applied with now: its weight, faded with its "off" states. */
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
    // IK weights on screen when a fade was interrupted, by chain; null when the fade starts from a state.
    private var frozenIk: Map<String, Float>? = null
    private val ikChains: Set<String> = asset.states.flatMapTo(HashSet()) { it.ik.keys } +
        asset.states.flatMap { this.motions[it.motion]?.ikCurveChains.orEmpty() }

    // Unwrapped progress of the transition source this update, so exit times still fire when a loop wraps.
    private var sourceProgress = 0f

    val isTransitioning get() = nextState != null

    /** Progress of the running crossfade, 0..1 (0 when none). Read by the Animator window in play mode. */
    val fadeProgress: Float get() = if (nextState == null || fadeDuration <= 0f) 0f else (fadeElapsed / fadeDuration).coerceIn(0f, 1f)

    /** The asset this machine runs. */
    val controller: AnimationControllerAsset get() = asset

    /**
     * IK weight of [chain] now: the current state's ([StateDef.ikWeight]) times its clip's IK weight curve at the
     * state's time (ANI-32), crossfaded linearly toward the next state's over the transition, so it ramps over the
     * transition's duration like the pose. An interrupted fade starts from the weight that was on screen.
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

    /**
     * The share of [names] in the pose now: 1 while one of them plays, 0 while none does, and ramping linearly over a
     * crossfade between one of them and another state. Empty [names]: 1 (every state).
     */
    fun stateWeight(names: Collection<String>): Float {
        if (names.isEmpty()) return 1f
        val from = if (currentState in names) 1f else 0f
        val ns = nextState ?: return from
        val t = if (fadeDuration <= 0f) 1f else (fadeElapsed / fadeDuration).coerceIn(0f, 1f)
        return from + ((if (ns in names) 1f else 0f) - from) * t
    }

    /** The motion [state] plays (for tools and tests). */
    fun motionOf(state: String): Motion = motions.getValue(states.getValue(state).motion)

    /**
     * Fade time in seconds into a state, by target state name, replacing the asset's transition durations. Gameplay
     * fills it from its character config so blend times are tuned there; states not listed keep the asset's.
     */
    val blendOverrides: MutableMap<String, Float> = HashMap()

    /**
     * Root motion (ANI-45): when set, every [update] puts the root's movement over that update in [rootDelta] (the
     * playing state's, crossfaded with the next state's by the fade weight). Null (the default) leaves it at zero.
     */
    var rootMotion: Pair<RootBone, RootMotionSettings>? = null

    /** The root bone [StateDef.pinRoot] states hold in place (set by the animation system); null: they are not pinned. */
    var pinRoot: RootBone? = null

    /** The root's movement during the last [update]; zero without [rootMotion]. */
    val rootDelta = RootDelta()

    /**
     * The state that leads the last [update] (the next state during a fade, else the current one) and the normalized
     * span it played, unrolled when it loops (ANI-47: its clip's warp windows bend the root motion). Null before any
     * update or without [rootMotion].
     */
    var leadSpan: LeadSpan? = null
        private set
    private val rootPart = RootDelta()

    // Unrolled time the last advance() reached (loops not wrapped, one-shots clamped).
    private var advancedTo = 0f

    /** Events fired during the last [update], in firing order. */
    val firedEvents = mutableListOf<FiredEvent>()

    init {
        asset.states.forEach { require(it.motion in this.motions) { "No motion '${it.motion}' for state '${it.name}'" } }
        ControllerParameters.seed(asset, parameters)
        evaluate()
    }

    /** Back to the default state at its start, without a crossfade (inspector Reset). Parameters are kept. */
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
        val raw = t + dt * state.speed / dur
        sourceProgress = raw
        fire(state, t, raw)
        advancedTo = if (state.loop) raw else raw.coerceIn(0f, 1f)
        return if (state.loop) raw - floor(raw) else raw.coerceIn(0f, 1f)
    }

    private fun stateRoot(state: String, from: Float, to: Float, root: Pair<RootBone, RootMotionSettings>): RootDelta {
        val def = states.getValue(state)
        return motions.getValue(def.motion).rootMotion(parameters, from, to, def.loop, root.first, root.second, rootPart)
    }

    // Events repeat every cycle when looping; the unrolled range [from, to) may span several cycles.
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
            if (asset.layers[i].blend == LayerBlend.ADDITIVE) addPoseMasked(pose, layer.pose, w, layerMasks[i], pose)
            else blendPosesMasked(pose, layer.pose, w, layerMasks[i] ?: BoneMask.all(pose.boneCount), pose)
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
        /** A [StateDef.pinRoot] state: the hips held on every axis but the heading. */
        val PINNED = RootMotionSettings(enabled = true, vertical = true, yaw = false)
    }
}
