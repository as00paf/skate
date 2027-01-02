package com.pafoid.skate.engine.gameplay.skate.player
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.Range
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

sealed interface ComboMove {
    /** E.g. "FS 180 Kickflip"; [spin] null: no spin. */
    data class Air(val trick: TrickType, val spin: BodySpin? = null) : ComboMove

    data class Grind(val type: GrindType) : ComboMove

    data class Manual(val type: ManualType) : ComboMove

    data class Grab(val type: GrabType, override val points: Int = 0) : ComboMove

    /** Only grabs score so far. */
    val points: Int get() = 0

    /** A spun ollie is named by its spin alone ("FS 180"). */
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
        is Grab -> string(type.nameKey, emptyArray())
    }
}

@Serializable
data class ComboTuning(
    /** Seconds after a flat-ground landing to start a manual before the combo ends. */
    var linkWindowSec: Float = 0.3f,
)

enum class ComboOutcome { LANDED, BAILED }

data class ComboResult(val moves: List<ComboMove>, val outcome: ComboOutcome) {
    /** 0 after a bail. */
    val points: Int get() = if (outcome == ComboOutcome.LANDED) moves.sumOf { it.points } else 0
}

/** Written through [ComboTracker]; nothing but [linkWindowSec] is saved. */
@Serializable
class SkateComboComponent(
    @Range(min = 0.0) var linkWindowSec: Float = ComboTuning().linkWindowSec,
) : Component() {
    /** Oldest first. */
    @Transient val moves: MutableList<ComboMove> = ArrayList()

    /** Null when the window is not open. */
    @Transient var linkLeft: Float? = null

    /** [resultCount] grows by one each time one ends. */
    @Transient var lastResult: ComboResult? = null
    @Transient var resultCount: Int = 0

    @Transient var landedTricks: Int = 0
    @Transient var lastLanded: ComboMove.Air? = null

    /** Of this frame's landing. */
    @Transient val landedGrabs: MutableList<ComboMove.Grab> = ArrayList()

    override fun reset() {
        moves.clear()
        linkLeft = null
        lastResult = null
        resultCount = 0
        landedTricks = 0
        lastLanded = null
        landedGrabs.clear()
    }

    companion object {
        fun of(config: SkateControllerConfig = SkateControllerConfig()) = SkateComboComponent(config.combo.linkWindowSec)
    }
}

/**
 * A flat landing opens the link window: a manual started in it continues the combo, otherwise it ends LANDED when the
 * window runs out. Holds no state of its own, so it can be made on the fly.
 */
class ComboTracker(val state: SkateComboComponent = SkateComboComponent()) {

    val moves: List<ComboMove> get() = state.moves

    val linkLeft: Float? get() = state.linkLeft

    val lastResult: ComboResult? get() = state.lastResult
    val resultCount: Int get() = state.resultCount

    fun add(move: ComboMove) {
        state.linkLeft = null
        state.moves += move
    }

    /** Nothing happens without a combo. */
    fun touchedFlat() {
        if (state.moves.isNotEmpty() && state.linkLeft == null) state.linkLeft = state.linkWindowSec
    }

    fun bail() {
        if (state.moves.isNotEmpty()) finish(ComboOutcome.BAILED)
    }

    fun update(dt: Float) {
        val left = state.linkLeft ?: return
        val next = left - dt
        if (next > 0f) state.linkLeft = next else finish(ComboOutcome.LANDED)
    }

    /** Without a result (respawn, new run). */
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
