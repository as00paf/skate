package com.pafoid.skate.editor.commands.render

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.config.EnvironmentPreset
import com.pafoid.skate.engine.ecs.config.FogMode
import org.joml.Vector3f

/** The environment values a weather preset sets: the sky colour and the fog. */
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

        /** The preset [environment] currently matches, or null when its sky or fog was edited by hand. */
        fun activePreset(environment: EnvironmentComponent): EnvironmentPreset? {
            val look = of(environment)
            return EnvironmentPreset.entries.firstOrNull { presets.getValue(it) == look }
        }
    }
}

/** Applies a weather preset ([EnvironmentComponent.applyPreset]) as one undo step. */
class ApplyEnvironmentPresetCommand(private val environment: EnvironmentComponent, private val preset: EnvironmentPreset) : Command {
    private val before: WeatherLook = WeatherLook.of(environment)

    val isNoOp: Boolean get() = before == WeatherLook.of(preset)

    override fun execute() = environment.applyPreset(preset)
    override fun undo() = before.applyTo(environment)

    override fun getDisplayName(): String = "Apply Weather Preset"
    override fun getTargetName(): String? = environment.gameObject?.name
}
