package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.assets.AssetFolder
import com.pafoid.skate.engine.gameplay.CharacterBehavior
import com.pafoid.skate.engine.gameplay.CharacterBehaviors
import com.pafoid.skate.engine.gameplay.WaterResponse
import com.pafoid.skate.engine.gameplay.ik.FootIkConfig
import com.pafoid.skate.engine.gameplay.ik.FootTarget
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * Marks an object as player-driven. Holds no tuning: on foot the player walks with its `LocomotionComponent`;
 * [behaviorId] optionally selects a registered game [CharacterBehavior] (none ships since GPL-40e: the skater is driven by its own components) whose
 * standalone config file is [configPath].
 */
@Serializable
class PlayerController(
    /** Registered game behavior; blank = none (on-foot locomotion only). */
    var behaviorId: String = "",
    @AssetRef(AssetFolder.DATA) var configPath: String = "",
    /** What entering water does to this player (GPL-32): nothing, or bail then respawn. */
    var waterResponse: WaterResponse = WaterResponse.NONE,
    /** Minimum seconds between a water bail and the respawn (a game behavior's own bail may last longer). */
    @Range(min = 0.0) var respawnDelay: Float = 0f,
) : Component() {

    /** Seconds left before a pending respawn (NaN: none); counted down by `RespawnSystem` (GPL-40d). */
    @Transient
    var respawnIn: Float = Float.NaN

    /** Foot IK tuning and the latest per-leg ground targets (written by `GroundProbeSystem` after each probe). */
    @Transient
    var footIk = FootIkConfig()

    @Transient
    val footTargets: List<FootTarget> = List(footIk.legs.size) { FootTarget() }

    @Transient
    var state: String = ""

    @Transient
    private var cached: CharacterBehavior? = null

    @Transient
    private var cachedId: String? = null

    @Transient
    private var cachedPath: String? = null

    /** The game behavior selected by [behaviorId] (re-created when the id or config path changes), or null. */
    val behavior: CharacterBehavior?
        get() {
            if (cachedId != behaviorId || cachedPath != configPath) {
                cached = CharacterBehaviors.create(behaviorId, configPath)
                cachedId = behaviorId
                cachedPath = configPath
            }
            return cached
        }

    override fun reset() {
        respawnIn = Float.NaN
    }

    /** Drops the cached behavior so the config file is re-read on next use (hot reload, editor edits). */
    fun reloadConfig() {
        cachedId = null
    }
}
