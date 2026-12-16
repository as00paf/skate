package com.pafoid.skate.editor.ui.handlers.environment

import com.pafoid.skate.editor.events.environment.EnvironmentAction
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.LookOps
import com.pafoid.skate.editor.operations.LookOps.EnvironmentProperty
import com.pafoid.skate.editor.operations.runInEditor
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.components.Component

class EnvironmentActionHandler(
    private val session: EditorSession,
    private val eventSystem: EventSystem,
) {
    private fun set(property: EnvironmentProperty, target: Component?, before: Any, after: Any) {
        LookOps.setEnvironment.runInEditor(session, LookOps.EnvironmentEdit(property, after, target = target, before = before))
    }

    init {
        with(eventSystem) {
            subscribe<EnvironmentAction.SetTimeOfDayRequested> { set(EnvironmentProperty.TIME_OF_DAY, it.dayNightCycle, it.oldTime, it.newTime) }
            subscribe<EnvironmentAction.SetAutoAmbientRequested> { set(EnvironmentProperty.AUTO_AMBIENT, it.dayNightCycle, it.oldValue, it.newValue) }
            subscribe<EnvironmentAction.SetSunDirectionRequested> { set(EnvironmentProperty.SUN_DIRECTION, it.lightConfig, it.oldValue, it.newValue) }
            subscribe<EnvironmentAction.SetSunColorRequested> { set(EnvironmentProperty.SUN_COLOR, it.lightConfig, it.oldValue, it.newValue) }
            subscribe<EnvironmentAction.SetSunIntensityRequested> { set(EnvironmentProperty.SUN_INTENSITY, it.lightConfig, it.oldValue, it.newValue) }
            subscribe<EnvironmentAction.SetShadowDistanceRequested> { set(EnvironmentProperty.SHADOW_DISTANCE, it.lightConfig, it.oldValue, it.newValue) }
            subscribe<EnvironmentAction.SetAutoCalculateBoundsRequested> { set(EnvironmentProperty.AUTO_CALCULATE_BOUNDS, it.lightConfig, it.oldValue, it.newValue) }
            subscribe<EnvironmentAction.SetStabilizeProjectionRequested> { set(EnvironmentProperty.STABILIZE_PROJECTION, it.lightConfig, it.oldValue, it.newValue) }
            subscribe<EnvironmentAction.SetDepthBiasRequested> { set(EnvironmentProperty.DEPTH_BIAS, it.lightConfig, it.oldValue, it.newValue) }
            subscribe<EnvironmentAction.SetSlopeScaledBiasRequested> { set(EnvironmentProperty.SLOPE_SCALED_BIAS, it.lightConfig, it.oldValue, it.newValue) }
            subscribe<EnvironmentAction.SetAmbientLightRequested> { set(EnvironmentProperty.AMBIENT_LIGHT, it.environment, it.oldValue, it.newValue) }
            subscribe<EnvironmentAction.SetAmbientIntensityRequested> { set(EnvironmentProperty.AMBIENT_INTENSITY, it.environment, it.oldValue, it.newValue) }
            subscribe<EnvironmentAction.ApplyPresetRequested> {
                LookOps.applyEnvironmentPreset.runInEditor(session, LookOps.WeatherPreset(it.preset, target = it.environment))
            }
        }
    }
}
