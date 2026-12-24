package com.pafoid.skate.editor.commands.render

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.config.EnvironmentPreset
import com.pafoid.skate.engine.ecs.config.FogMode
import com.pafoid.skate.engine.render.clouds.CloudLayerComponent
import com.pafoid.skate.engine.render.clouds.CloudWeather
import org.joml.Vector3f

data class WeatherLook(
    val skyColor: Vector3f,
    val fogColor: Vector3f,
    val fogMode: FogMode,
    val fogDensity: Float,
    val fogHeight: Float,
    val fogHeightFalloff: Float,
) {
    fun applyTo(environment: EnvironmentComponent) {
        environment.skyColor.set(skyColor)
        environment.fogColor.set(fogColor)
        environment.fogMode = fogMode
        environment.fogDensity = fogDensity
        environment.fogHeight = fogHeight
        environment.fogHeightFalloff = fogHeightFalloff
    }

    companion object {
        fun of(environment: EnvironmentComponent) = WeatherLook(
            Vector3f(environment.skyColor), Vector3f(environment.fogColor), environment.fogMode,
            environment.fogDensity, environment.fogHeight, environment.fogHeightFalloff,
        )

        private val presets: Map<EnvironmentPreset, WeatherLook> =
            EnvironmentPreset.entries.associateWith { of(EnvironmentComponent().apply { applyPreset(it) }) }

        fun of(preset: EnvironmentPreset): WeatherLook = presets.getValue(preset)

        fun activePreset(environment: EnvironmentComponent, clouds: CloudLayerComponent?): EnvironmentPreset? {
            val look = of(environment)
            return EnvironmentPreset.entries.firstOrNull { presets.getValue(it) == look && shows(it, clouds) }
        }

        private fun shows(preset: EnvironmentPreset, clouds: CloudLayerComponent?): Boolean {
            val wanted = CloudWeather.of(preset)
            return clouds == null || wanted == null || CloudWeather.of(clouds) == wanted
        }
    }
}

class ApplyEnvironmentPresetCommand(
    private val environment: EnvironmentComponent,
    private val clouds: CloudLayerComponent?,
    private val preset: EnvironmentPreset,
) : Command {
    private val before: WeatherLook = WeatherLook.of(environment)
    private val cloudsBefore: CloudWeather? = clouds?.let(CloudWeather::of)

    val isNoOp: Boolean = WeatherLook.activePreset(environment, clouds) == preset

    override fun execute() {
        environment.applyPreset(preset)
        clouds?.applyPreset(preset)
    }

    override fun undo() {
        before.applyTo(environment)
        clouds?.let { cloudsBefore?.applyTo(it) }
    }

    override fun getDisplayName(): String = "Apply Weather Preset"
    override fun getTargetName(): String? = environment.gameObject?.name
}
