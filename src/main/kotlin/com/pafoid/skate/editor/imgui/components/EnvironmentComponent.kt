package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.events.ComponentFieldAction
import com.pafoid.skate.editor.imgui.EnumLabels
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.environment.WindField
import imgui.ImGui
import kotlin.math.abs

/** Wind presets of the Environment inspector (EDT-90): the speeds of [WindField]'s calm, breeze, strong and storm. */
enum class WindPreset(val speed: Float) {
    CALM(WindField.CALM),
    BREEZE(WindField.BREEZE),
    STRONG(WindField.STRONG),
    STORM(WindField.STORM);

    companion object {
        /** The preset whose speed [speed] is, or null for a custom speed. */
        fun of(speed: Float): WindPreset? = entries.firstOrNull { abs(it.speed - speed) < 1e-3f }
    }
}

private const val KEY = "component.EnvironmentComponent"
private val WIND_FIELDS = setOf(
    "windDirection", "windSpeed", "windGustStrength", "windGustScale", "windTurbulence", "animateInEditor", "windCycleButton",
)
private val WIND_SPEED = EnvironmentComponent::class.java.getDeclaredField("windSpeed").apply { isAccessible = true }

/** The sky rows drawn above the sky texture picker (REN-50). */
private val SKY_FIELDS = setOf("skyColor", "skyTint", "skyExposure", "skyRotation")
private val SKY_TEXTURE = EnvironmentComponent::class.java.getDeclaredField("skyTexture").apply { isAccessible = true }

/**
 * The sky texture / HDRI (REN-50, REN-46): a Textures asset picker and drop target; a change is one undoable field
 * command. The file loads through `getTexture`, which reads project and engine files in the editor (the pack-only
 * `resolveTexture` found nothing there, so a pick did nothing) and keeps the path the scene save makes relative.
 */
internal fun EnvironmentComponent.skyTextureRow(engine: Engine) {
    textureRefRow(engine, "environment.skyTexture", "$KEY.skyTexture", skyTexture, engine.assetsManager::getTexture) { texture ->
        skyTextureEdit(texture)?.let(engine.eventSystem::publish)
    }
}

/** The undoable edit that makes [texture] the sky (null: no sky texture, REN-46); null when it already is. */
internal fun EnvironmentComponent.skyTextureEdit(texture: Texture?): ComponentFieldAction.Set? =
    if (texture === skyTexture) null else ComponentFieldAction.Set(this, SKY_TEXTURE, texture)

/**
 * Environment inspector: the generic rows, with the wind (REN-29 §3.1) gathered in a Wind section that starts with
 * a preset combo (EDT-90). A preset sets the wind speed through an undoable field command; the other rows go through
 * the shared edit tracker.
 */
fun EnvironmentComponent.imgui(engine: Engine) {
    val all = Component.getCachedFields(javaClass).map { it.name }.toSet()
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
                    engine.eventSystem.publish(ComponentFieldAction.Set(this, WIND_SPEED, preset.speed))
                }
            }
            ImGui.endCombo()
        }
    }
}
