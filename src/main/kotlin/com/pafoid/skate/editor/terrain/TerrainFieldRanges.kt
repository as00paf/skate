package com.pafoid.skate.editor.terrain

import com.pafoid.skate.editor.imgui.components.FieldRange
import com.pafoid.skate.engine.ecs.components.TerrainLayer
import com.pafoid.skate.engine.procedural.NoiseSettings
import com.pafoid.skate.engine.terrain.BiomeClimate
import com.pafoid.skate.engine.terrain.CurvePoint
import com.pafoid.skate.engine.terrain.LayerRule
import com.pafoid.skate.engine.terrain.ScatterRule
import com.pafoid.skate.engine.terrain.TerrainStamp
import com.pafoid.skate.engine.terrain.TerrainStep
import java.lang.reflect.Field
import kotlin.reflect.KProperty1
import kotlin.reflect.jvm.javaField

internal object TerrainFieldRanges {
    private val noise: Map<KProperty1<*, *>, FieldRange> = mapOf(
        NoiseSettings::frequency to TerrainRanges.FREQUENCY,
        NoiseSettings::octaves to TerrainRanges.OCTAVES,
        NoiseSettings::lacunarity to TerrainRanges.LACUNARITY,
        NoiseSettings::gain to TerrainRanges.GAIN,
        NoiseSettings::weightedStrength to TerrainRanges.WEIGHTED_STRENGTH,
        NoiseSettings::pingPongStrength to TerrainRanges.PING_PONG_STRENGTH,
        NoiseSettings::cellularJitter to TerrainRanges.CELLULAR_JITTER,
        NoiseSettings::warpAmplitude to TerrainRanges.WARP_AMPLITUDE,
        NoiseSettings::warpFrequency to TerrainRanges.WARP_FREQUENCY,
        NoiseSettings::amplitude to TerrainRanges.NOISE_AMPLITUDE,
        NoiseSettings::bias to TerrainRanges.NOISE_BIAS,
    )

    private val steps: Map<KProperty1<*, *>, FieldRange> = mapOf(
        TerrainStep.Noise::amplitude to TerrainRanges.STEP_AMPLITUDE,
        TerrainStep.Noise::offset to TerrainRanges.STEP_OFFSET,
        TerrainStep.DomainWarp::strength to TerrainRanges.WARP_STRENGTH,
        TerrainStep.Falloff::inner to TerrainRanges.FALLOFF_EDGE,
        TerrainStep.Falloff::outer to TerrainRanges.FALLOFF_EDGE,
        TerrainStep.Falloff::floor to TerrainRanges.FALLOFF_FLOOR,
        TerrainStep.Terrace::steps to TerrainRanges.TERRACE_STEPS,
        TerrainStep.Terrace::sharpness to TerrainRanges.UNIT,
        TerrainStep.Clamp::min to TerrainRanges.CLAMP,
        TerrainStep.Clamp::max to TerrainRanges.CLAMP,
        CurvePoint::x to TerrainRanges.CURVE,
        CurvePoint::y to TerrainRanges.CURVE,
    )

    private val rules: Map<KProperty1<*, *>, FieldRange> = mapOf(
        TerrainLayer::tilingMetres to TerrainRanges.TILING,
        LayerRule::weight to TerrainRanges.WEIGHT,
        LayerRule::minHeight to TerrainRanges.HEIGHT,
        LayerRule::maxHeight to TerrainRanges.HEIGHT,
        LayerRule::minSlope to TerrainRanges.SLOPE,
        LayerRule::maxSlope to TerrainRanges.SLOPE,
        LayerRule::blendHeight to TerrainRanges.BLEND_HEIGHT,
        LayerRule::blendSlope to TerrainRanges.BLEND_SLOPE,
        BiomeClimate::lapseRate to TerrainRanges.LAPSE_RATE,
        BiomeClimate::gridSize to TerrainRanges.GRID_SIZE,
        BiomeClimate::borderSharpness to TerrainRanges.BORDER_SHARPNESS,
        TerrainStamp::priority to TerrainRanges.PRIORITY,
    )

    private val scatter: Map<KProperty1<*, *>, FieldRange> = mapOf(
        ScatterRule::densityPer100m2 to TerrainRanges.DENSITY,
        ScatterRule::minSpacing to TerrainRanges.SPACING,
        ScatterRule::minHeight to TerrainRanges.HEIGHT,
        ScatterRule::maxHeight to TerrainRanges.HEIGHT,
        ScatterRule::minSlope to TerrainRanges.SLOPE,
        ScatterRule::maxSlope to TerrainRanges.SLOPE,
        ScatterRule::scaleMin to TerrainRanges.SCALE,
        ScatterRule::scaleMax to TerrainRanges.SCALE,
        ScatterRule::yawJitter to TerrainRanges.YAW_JITTER,
        ScatterRule::alignToNormal to TerrainRanges.UNIT,
        ScatterRule::streamRadius to TerrainRanges.STREAM_RADIUS,
        ScatterRule::fadeStart to TerrainRanges.STREAM_RADIUS,
        ScatterRule::maxEntities to TerrainRanges.MAX_ENTITIES,
        ScatterRule::respawnAfterSeconds to TerrainRanges.RESPAWN,
    )

    private val byField: Map<Field?, FieldRange> = (noise + steps + rules + scatter).mapKeys { it.key.javaField }

    fun of(field: Field): FieldRange? = byField[field]
}
