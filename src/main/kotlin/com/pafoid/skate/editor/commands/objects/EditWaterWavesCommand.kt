package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.SetValueCommand
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.environment.GerstnerWave
import com.pafoid.skate.engine.environment.WaterWaves
import org.joml.Vector2f

/**
 * The parts of a [WaterComponent] a preset or the per-wave editor changes: the waves (deep copies), the flow and the
 * material.
 */
data class WaterWaveSettings(val waves: List<GerstnerWave>, val flow: Vector2f, val material: String) {

    fun validated() = copy(
        waves = waves.take(WaterWaves.MAX_WAVES).map {
            it.copy(
                wavelength = it.wavelength.coerceAtLeast(MIN_WAVELENGTH),
                amplitude = it.amplitude.coerceAtLeast(0f),
                steepness = it.steepness.coerceIn(0f, 1f),
            )
        },
    )

    fun applyTo(water: WaterComponent) {
        water.waves.clear()
        water.waves.addAll(waves.map { it.copy() })
        water.flowVelocity.set(flow)
        water.material = material
    }

    companion object {
        const val MIN_WAVELENGTH = 0.05f

        fun of(water: WaterComponent) =
            WaterWaveSettings(water.waves.map { it.copy() }, Vector2f(water.flowVelocity), water.material)
    }
}

class EditWaterWavesCommand(water: WaterComponent, before: WaterWaveSettings, after: WaterWaveSettings) : SetValueCommand<WaterWaveSettings>(
    before.copy(waves = before.waves.map { it.copy() }, flow = Vector2f(before.flow)), after.validated(), { water.name }, { it.applyTo(water) },
)
