package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.gameplay.traversal.LedgeHold
import com.pafoid.skate.engine.gameplay.traversal.LedgeRefusal
import com.pafoid.skate.engine.gameplay.traversal.LedgeTuning
import com.pafoid.skate.engine.gameplay.traversal.MovePath
import com.pafoid.skate.engine.gameplay.traversal.TraversalBands
import com.pafoid.skate.engine.gameplay.traversal.TraversalResult
import com.pafoid.skate.engine.gameplay.traversal.TraversalSensor
import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import com.pafoid.skate.engine.gameplay.traversal.VaultPlan
import com.pafoid.skate.engine.gameplay.traversal.VaultRefusal
import com.pafoid.skate.engine.gameplay.traversal.VaultTuning
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * Parkour moves for a player character (GPL-55, ANI-33 §4.4): which moves are allowed, how they trigger, the sensor's
 * height and distance bands and the vault's tuning. `TraversalSystem` reads it each frame; while a move plays the body
 * is kinematic and follows the move, and on-foot locomotion waits.
 *
 * - **Vault:** jump near a box between the step and vault heights; with [autoVault], running into one at
 *   [autoVaultSpeed] or faster vaults on its own (human decision Q5).
 * - **Ledge (GPL-56):** jump near a ledge between the vault and ledge heights to grab it and hang; then shimmy
 *   sideways along it, climb up (jump or push toward the wall) or drop (crouch or pull away).
 */
@Serializable
class TraversalComponent(
    /** Vault over waist-high obstacles. */
    var vault: Boolean = true,
    /** Running into a vaultable box vaults without the jump button. */
    var autoVault: Boolean = true,
    /** Horizontal speed (m/s) from which running into a box vaults on its own; at a walk, jump to vault. */
    @Range(min = 0.0) var autoVaultSpeed: Float = 5f,
    /** What the sensor sees ahead: reach, step / vault / ledge heights, contact distances and tolerances. */
    var bands: TraversalBands = TraversalBands(),
    /** How the vault moves the body. */
    var vaultTuning: VaultTuning = VaultTuning(),
    /** Grab ledges, hang, shimmy, climb up and drop. */
    var ledge: Boolean = true,
    /** How ledge moves move the body. */
    var ledgeTuning: LedgeTuning = LedgeTuning(),
    /** Animation clip (controller state request) per move state name. */
    var animations: Map<String, String> = LinkedHashMap(DEFAULT_ANIMATIONS),
) : Component() {

    /** The move playing now. */
    @Transient var state: TraversalState = TraversalState.NONE
    /** Seconds into the move, in the move's own time (scaled by its rate). */
    @Transient var time: Float = 0f
    /** The vault playing now, null otherwise. */
    @Transient var plan: VaultPlan? = null
    /** Why the last vault the sensor offered did not start (null: the last one started). */
    @Transient var lastRefusal: VaultRefusal? = null
    /** The ledge held now (grab, hang, shimmy, climb up), null otherwise. */
    @Transient var hold: LedgeHold? = null
    /** The path of the grab or climb up playing now. */
    @Transient var path: MovePath? = null
    /** Why the last ledge grab or climb up did not start (null: it did). */
    @Transient var lastLedgeRefusal: LedgeRefusal? = null
    /** The sensor's last reading, for the inspector and debug draw. */
    @Transient var lastReading: TraversalResult = TraversalResult.NOTHING
    /** The sensor over the scene's physics (made by `TraversalStep`). */
    @Transient var sensor: TraversalSensor? = null

    /** A move is playing: the body follows it, locomotion waits. */
    val active: Boolean get() = state != TraversalState.NONE

    override fun reset() {
        state = TraversalState.NONE
        time = 0f
        plan = null
        lastRefusal = null
        hold = null
        path = null
        lastLedgeRefusal = null
        lastReading = TraversalResult.NOTHING
        sensor?.reset()
    }

    companion object {
        val DEFAULT_ANIMATIONS: Map<String, String> = mapOf(
            TraversalState.VAULT.name to "vault",
            TraversalState.GRAB.name to "ledge_grab",
            TraversalState.HANG.name to "hang",
            TraversalState.SHIMMY.name to "shimmy",
            TraversalState.CLIMB_UP.name to "climb_up",
        )
    }
}
