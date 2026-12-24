package com.pafoid.skate.engine.input

/**
 * Action values set from outside the devices (an [InputTimeline]): [ActionInputReader] reads them next to the
 * bindings, as one more source of the action. The larger magnitude wins, as between two bindings; the action's
 * context must be active, as for a binding; the input scheme does not filter them.
 */
class ScriptedActions {
    private val values = HashMap<String, Float>()
    private val taps = HashSet<String>()

    /** The scripted value of [action], 0 when none is set. */
    fun value(action: String): Float = values[action] ?: 0f

    /** Holds [action] at [value]; 0 lets it go. */
    fun set(action: String, value: Float) {
        taps.remove(action)
        if (value == 0f) values.remove(action) else values[action] = value
    }

    /** Holds [action] at 1 until the next [endFrame]. */
    fun tap(action: String) {
        values[action] = 1f
        taps.add(action)
    }

    /** Lets go of the actions tapped this frame. */
    fun endFrame() {
        if (taps.isEmpty()) return
        taps.forEach(values::remove)
        taps.clear()
    }

    fun clear() {
        values.clear()
        taps.clear()
    }

    /** Actions currently held, for tests and tools. */
    val held: Map<String, Float> get() = values.toMap()
}

/**
 * Plays an [InputTimeline] into [ScriptedActions] and, for raw codes, [ScriptedDevices], one [step] per
 * simulated frame. Frame keys count steps (the first
 * step is frame 0); second keys fire on the first step whose start time (the sum of the previous steps' `dt`) has
 * reached them. Events due on the same step apply in the file's order.
 */
class InputTimelinePlayer(
    val timeline: InputTimeline,
    private val target: ScriptedActions,
    /** Types a [TimelineInput.Text] event's text. */
    private val typeText: (String) -> Unit = {},
    /** Holds the raw keys and buttons; null drops them. */
    private val devices: ScriptedDevices? = null,
    /** The scripted values of a local player's input, for events with a `player`; null drops them. */
    players: (Int) -> ScriptedActions? = { null },
) {
    private val playerTargets: Map<Int, ScriptedActions> =
        timeline.events.map { it.player }.filter { it >= 0 }.distinct()
            .mapNotNull { p -> players(p)?.let { p to it } }.toMap()

    private val done = BooleanArray(timeline.events.size)
    private var remaining = timeline.events.size

    /** Steps played so far: the frame number of the next [step]. */
    var frame: Int = 0
        private set

    /** Simulated seconds since the timeline started: the start time of the next [step]. */
    var time: Double = 0.0
        private set

    /** True once every event has fired (a tap's release may still be due on the next step). */
    val isFinished: Boolean get() = remaining == 0

    /**
     * Plays the frame that starts now and lasts [dt] seconds: releases last frame's taps, applies the due events,
     * then advances the clock. Call once per frame, before the devices and the actions are sampled.
     */
    fun step(dt: Float) {
        devices?.nextFrame()
        target.endFrame()
        playerTargets.values.forEach(ScriptedActions::endFrame)
        if (remaining > 0) {
            timeline.events.forEachIndexed { i, e ->
                if (!done[i] && isDue(e.at)) {
                    done[i] = true
                    remaining--
                    apply(e)
                }
            }
        }
        frame++
        time += dt
    }

    private fun isDue(at: TimelineAt): Boolean = when (at) {
        is TimelineAt.Frame -> at.frame <= frame
        is TimelineAt.Seconds -> at.seconds <= time + EPSILON
    }

    private fun apply(e: TimelineEvent) {
        if (e.source != null) {
            devices?.apply(e.source, e.pad ?: 0, e.input)
            return
        }
        val to = if (e.player < 0) target else playerTargets[e.player] ?: return
        when (val input = e.input) {
            is TimelineInput.Value -> to.set(e.action, input.value)
            is TimelineInput.Press -> to.set(e.action, if (input.down) 1f else 0f)
            TimelineInput.Tap -> to.tap(e.action)
            is TimelineInput.Text -> typeText(input.text)
        }
    }

    private companion object {
        const val EPSILON = 1e-4
    }
}
