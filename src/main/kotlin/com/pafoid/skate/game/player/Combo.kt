package com.pafoid.skate.game.player

import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.Range
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/** One link of a combo chain (GPL-23): a trick landed in the air, a grind or a manual. */
sealed interface ComboMove {
    /** Board trick with its body spin, e.g. "FS 180 Kickflip" ([spin] null: no spin). */
    data class Air(val trick: TrickType, val spin: BodySpin? = null) : ComboMove

    data class Grind(val type: GrindType) : ComboMove

    data class Manual(val type: ManualType) : ComboMove

    /**
     * The display name, built from game strings: [string] resolves a key with format arguments. A spun ollie is named
     * by its spin alone ("FS 180").
     */
    fun label(string: (key: String, args: Array<out Any>) -> String): String = when (this) {
        is Air -> {
            val spinName = spin?.let { string(it.side.nameKey, arrayOf(it.degrees)) }
            when {
                spinName == null -> string(trick.nameKey, emptyArray())
                trick == TrickType.OLLIE -> spinName
                else -> "$spinName ${string(trick.nameKey, emptyArray())}"
            }
        }
        is Grind -> string(type.nameKey, emptyArray())
        is Manual -> string(type.nameKey, emptyArray())
    }
}

/** Combo tuning (GPL-23 §4); no points or score yet. */
@Serializable
data class ComboTuning(
    /** Seconds after a flat-ground landing to start a manual before the combo ends. */
    var linkWindowSec: Float = 0.3f,
)

/** How a combo ended: [LANDED] after the link window passed, [BAILED] when the rider fell. */
enum class ComboOutcome { LANDED, BAILED }

/** A finished combo, kept for the HUD. */
data class ComboResult(val moves: List<ComboMove>, val outcome: ComboOutcome)

/**
 * The combo chain of a skater (GPL-23, GPL-40e): its tuning and the chain in progress, the last result and the trick
 * counts the HUD reads. Written through [ComboTracker] by `SkateStateSystem`; nothing but [linkWindowSec] is saved.
 */
@Serializable
class SkateComboComponent(
    /** Seconds after a flat-ground landing to start a manual before the combo ends. */
    @Range(min = 0.0) var linkWindowSec: Float = ComboTuning().linkWindowSec,
) : Component() {
    /** The combo in progress, oldest first (empty: none). */
    @Transient val moves: MutableList<ComboMove> = ArrayList()

    /** Seconds left in the link window, or null when it is not open. */
    @Transient var linkLeft: Float? = null

    /** The last combo that ended; [resultCount] grows by one each time one ends. */
    @Transient var lastResult: ComboResult? = null
    @Transient var resultCount: Int = 0

    /** Tricks landed cleanly so far and the last one, with its spin (for the HUD). */
    @Transient var landedTricks: Int = 0
    @Transient var lastLanded: ComboMove.Air? = null

    override fun reset() {
        moves.clear()
        linkLeft = null
        lastResult = null
        resultCount = 0
        landedTricks = 0
        lastLanded = null
    }

    companion object {
        fun of(config: SkateControllerConfig = SkateControllerConfig()) = SkateComboComponent(config.combo.linkWindowSec)
    }
}

/**
 * Chains the tricks done between two flat-ground landings (GPL-23 §4). Grinds and manuals keep the combo going. A
 * landing on flat ground opens the link window: a manual started in it continues the combo, otherwise the combo
 * ends ([ComboOutcome.LANDED]) when the window runs out. A bail loses it ([ComboOutcome.BAILED]). Pure logic over a
 * [SkateComboComponent], which holds all the state (the tracker holds none, so it can be made on the fly): the skate
 * state system reports what happens, the HUD reads [moves] and [lastResult].
 */
class ComboTracker(val state: SkateComboComponent = SkateComboComponent()) {

    /** The combo in progress, oldest first (empty: none). */
    val moves: List<ComboMove> get() = state.moves

    /** Seconds left in the link window, or null when it is not open. */
    val linkLeft: Float? get() = state.linkLeft

    /** The last combo that ended; [resultCount] grows by one each time one ends. */
    val lastResult: ComboResult? get() = state.lastResult
    val resultCount: Int get() = state.resultCount

    /** Adds [move] to the combo; inside the link window it continues the combo. */
    fun add(move: ComboMove) {
        state.linkLeft = null
        state.moves += move
    }

    /** The rider is rolling on flat ground again: the link window opens (nothing happens without a combo). */
    fun touchedFlat() {
        if (state.moves.isNotEmpty() && state.linkLeft == null) state.linkLeft = state.linkWindowSec
    }

    /** The rider fell: the combo is lost. */
    fun bail() {
        if (state.moves.isNotEmpty()) finish(ComboOutcome.BAILED)
    }

    /** Runs the link window; the combo ends when it runs out. */
    fun update(dt: Float) {
        val left = state.linkLeft ?: return
        val next = left - dt
        if (next > 0f) state.linkLeft = next else finish(ComboOutcome.LANDED)
    }

    /** Drops the combo in progress without a result (respawn, new run). */
    fun reset() {
        state.moves.clear()
        state.linkLeft = null
    }

    private fun finish(outcome: ComboOutcome) {
        state.lastResult = ComboResult(state.moves.toList(), outcome)
        state.resultCount++
        reset()
    }
}
