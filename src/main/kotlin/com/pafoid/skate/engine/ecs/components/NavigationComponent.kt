package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.gameplay.navigation.NavBakeSettings
import com.pafoid.skate.engine.gameplay.navigation.NavGrid
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.LayerMask
import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Vector3f
import kotlin.jvm.Transient as JvmTransient

/**
 * Only static colliders on [walkableLayers] count. Path queries share [maxExpansionsPerFrame] search steps per frame.
 */
@Serializable
class NavigationComponent(
    @Contextual var size: Vector3f = Vector3f(40f, 10f, 40f),
    @Range(min = 0.05, max = 2.0, step = 0.05) var cellSize: Float = 0.25f,
    @Range(min = 0.05, max = 5.0) var agentRadius: Float = 0.35f,
    @Range(min = 0.1, max = 10.0) var agentHeight: Float = 1.8f,
    @Range(min = 0.0, max = 89.0) var maxSlope: Float = 45f,
    @Range(min = 0.0, max = 2.0) var stepHeight: Float = 0.4f,
    @LayerMask var walkableLayers: Int = ALL_LAYERS,
    @Range(min = 1.0, max = 1_000_000.0) var maxExpansionsPerFrame: Int = 4000,
    var debugDraw: Boolean = false,
    /** The baked `.nav` asset (GUID) saved by the editor's Bake; blank: baked at Play. */
    @field:AssetRef(AssetFolder.DATA, endsWith = ".nav") var navData: String = "",
) : Component() {

    @Transient @JvmTransient var grid: NavGrid? = null

    @Transient @Readout var bakedCells: Int = 0

    @Transient @Readout var bakeMillis: Float = 0f

    fun bakeSettings(center: Vector3f): NavBakeSettings = NavBakeSettings(
        min = Vector3f(size).mul(-0.5f).add(center),
        max = Vector3f(size).mul(0.5f).add(center),
        cellSize = cellSize,
        agentRadius = agentRadius,
        agentHeight = agentHeight,
        maxSlope = maxSlope,
        stepHeight = stepHeight,
        layerMask = walkableLayers,
    )
}
