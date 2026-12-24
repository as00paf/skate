package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.render.clouds.CloudLayerComponent
import com.pafoid.skate.engine.render.clouds.CloudMarchSettings
import com.pafoid.skate.engine.render.clouds.CloudTier
import com.pafoid.skate.engine.render.clouds.CloudTiers
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import imgui.ImGui

private const val KEY = "component.CloudLayerComponent"
private const val HALF = 2

internal enum class CloudSection(val key: String, val fields: Set<String>) {
    GENERAL("general", setOf("quality", "seed", "weatherMap")),
    SHAPE("shape", setOf("coverage", "density", "cloudType", "shapeScale", "detailErosion")),
    ALTITUDE("altitude", setOf("altitude", "thickness")),
    WIND("wind", setOf("followWind", "windSpeedMultiplier", "windDirectionOffset", "evolutionSpeed")),
    LIGHTING(
        "lighting",
        setOf(
            "sunScattering", "ambientIntensity", "forwardScattering", "backScattering", "powder", "absorptionTint",
            "castShadows", "shadowStrength",
        ),
    ),
}

fun CloudLayerComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    for (section in CloudSection.entries) {
        val key = "$KEY.section.${section.key}"
        sectionHeader(strings.getString(key))
        Tooltips.showIfPresent(strings, key + Tooltips.SUFFIX)
        reflectedOnly(engine, section.fields)
        if (section == CloudSection.GENERAL) activeTierRow(engine)
    }
}

private fun CloudLayerComponent.activeTierRow(engine: Engine) {
    val strings = engine.stringManager
    val march = engine.renderer.renderResources.renderPasses.cloudMarch
    val tier = activeTierKey(PostProcessConfig.shared.quality, march.available)
    inspectorRow(strings, "clouds.activeTier", "$KEY.activeTier") {
        ImGui.pushTextWrapPos(0f)
        ImGui.textDisabled(strings.getString(tier))
        ImGui.popTextWrapPos()
    }
}

internal fun CloudLayerComponent.activeTierKey(graphics: PostProcessQuality, volumetricAvailable: Boolean): String =
    when (CloudTiers.resolve(this, graphics, volumetricAvailable)) {
        CloudTier.OFF -> "$KEY.activeTier.off"
        CloudTier.FLAT -> "$KEY.activeTier.flat"
        CloudTier.VOLUMETRIC ->
            if (CloudMarchSettings.of(graphics).divisor == HALF) {
                "$KEY.activeTier.volumetric_half"
            } else {
                "$KEY.activeTier.volumetric_quarter"
            }
    }
