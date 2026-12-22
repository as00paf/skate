package com.pafoid.skate.engine.gameplay.skate.customize

import com.pafoid.skate.engine.ecs.components.Range
import kotlinx.serialization.Serializable

/** The shot of the skater and the upright board behind the Customize screen ([LookPreviewSystem]). */
@Serializable
data class LookPreviewTuning(
    /** Metres from the skater. */
    @field:Range(min = 0.5, max = 20.0) var distance: Float = 3.8f,
    /** Degrees off the skater's front, + toward its left; a regular rider looks to its right. */
    @field:Range(min = -180.0, max = 180.0) var angle: Float = -30f,
    /** Degrees above the horizon; negative looks up, under the brim of a cap. */
    @field:Range(min = -30.0, max = 80.0) var pitch: Float = -6f,
    /** Metres above the skater's feet. */
    var aimHeight: Float = 0.9f,
    /** Vertical, in degrees. */
    @field:Range(min = 10.0, max = 120.0) var fov: Float = 35f,
    /** How far right of the centre the subject sits, clear of the menu: 0 = centre, 1 = the screen's edge. */
    @field:Range(min = -1.0, max = 1.0) var screenShift: Float = 0.35f,
    /** Metres from the skater to the upright board, to the right on screen. */
    var boardGap: Float = 0.75f,
    /** Metres from the skater's feet to the middle of the upright board. */
    var boardHeight: Float = 0.9f,
)
