package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.render.WeatherLook
import com.pafoid.skate.editor.imgui.EnumLabels
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.operations.ComponentOps
import com.pafoid.skate.editor.operations.LookOps
import com.pafoid.skate.editor.ui.actions.ComponentEdits
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.getCachedFields
import com.pafoid.skate.engine.ecs.config.EnvironmentPreset
import com.pafoid.skate.engine.environment.WindField
import imgui.ImGui
import kotlin.math.abs

enum class WindPreset(val speed: Float) {
    CALM(WindField.CALM),
    BREEZE(WindField.BREEZE),
    STRONG(WindField.STRONG),
    STORM(WindField.STORM);

    companion object {
        fun of(speed: Float): WindPreset? = entries.firstOrNull { abs(it.speed - speed) < 1e-3f }
    }
}

private const val KEY = "component.EnvironmentComponent"
private val WIND_FIELDS = setOf(
    "windDirection", "windSpeed", "windGustStrength", "windGustScale", "windTurbulence", "animateInEditor", "windCycleButton",
)
private val WIND_SPEED = EnvironmentComponent::class.java.getDeclaredField("windSpeed").apply { isAccessible = true }

private val SKY_FIELDS = setOf("skyColor", "skyTint", "skyExposure", "skyRotation")
private val SKY_TEXTURE = EnvironmentComponent::class.java.getDeclaredField("skyTexture").apply { isAccessible = true }

internal fun EnvironmentComponent.skyTextureRow(engine: Engine) {
    textureRefRow(engine, "environment.skyTexture", "$KEY.skyTexture", skyTexture, engine.assetsManager::getTexture) { texture ->
        skyTextureEdit(texture)?.let { EditorViews.run(ComponentOps.set, it) }
    }
}

internal fun EnvironmentComponent.skyTextureEdit(texture: Texture?): ComponentOps.SetValue? =
    if (texture === skyTexture) null else ComponentOps.SetValue(this, SKY_TEXTURE, texture)

/**
 * Environment inspector: a weather preset combo, then the generic rows, with the wind gathered in a Wind section that
 * starts with a preset combo.
 */
fun EnvironmentComponent.imgui(engine: Engine) {
    val all = getCachedFields(javaClass).map { it.name }.toSet()
    weatherPresetRow(engine)
    reflectedImgui(engine, skip = all - SKY_FIELDS)
    skyTextureRow(engine)
    reflectedImgui(engine, skip = WIND_FIELDS + SKY_FIELDS + SKY_TEXTURE.name)

    val strings = engine.stringManager
    sectionHeader(strings.getString("$KEY.wind"))
    Tooltips.showIfPresent(strings, "$KEY.wind${Tooltips.SUFFIX}")
    windPresetRow(engine)
    reflectedImgui(engine, skip = all - WIND_FIELDS)
}

/** The wind preset combo: a combo, not a row of buttons, so it fits a narrow inspector in any language and scale. */
internal fun EnvironmentComponent.windPresetRow(engine: Engine) {
    val strings = engine.stringManager
    val active = WindPreset.of(windSpeed)
    val preview = active?.let { EnumLabels.of(strings, it) } ?: strings.getString("$KEY.windPreset.custom")
    inspectorRow(strings, "environment.windPreset", "$KEY.windPreset") {
        if (ImGui.beginCombo("##environment.windPreset", preview)) {
            WindPreset.entries.forEach { preset ->
                if (ImGui.selectable(EnumLabels.of(strings, preset), preset == active) && preset != active) {
                    ComponentEdits.set(this, WIND_SPEED, preset.speed)
                }
            }
            ImGui.endCombo()
        }
    }
}

/** The weather preset combo: sets the sky colour and fog as one undo step; "Custom" once they were edited by hand. */
internal fun EnvironmentComponent.weatherPresetRow(engine: Engine) {
    val strings = engine.stringManager
    val active = WeatherLook.activePreset(this)
    val preview = active?.let { EnumLabels.of(strings, it) } ?: strings.getString("$KEY.weatherPreset.custom")
    inspectorRow(strings, "environment.weatherPreset", "$KEY.weatherPreset") {
        if (ImGui.beginCombo("##environment.weatherPreset", preview)) {
            EnvironmentPreset.entries.forEach { preset ->
                if (ImGui.selectable(EnumLabels.of(strings, preset), preset == active)) {
                    weatherPresetArgs(preset)?.let { EditorViews.run(LookOps.applyEnvironmentPreset, it) }
                }
            }
            ImGui.endCombo()
        }
    }
}

/** The `look.applyEnvironmentPreset` arguments for [preset], or null when the environment already matches it. */
internal fun EnvironmentComponent.weatherPresetArgs(preset: EnvironmentPreset): LookOps.WeatherPreset? =
    if (WeatherLook.activePreset(this) == preset) null else LookOps.WeatherPreset(preset, target = this)
