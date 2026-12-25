package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CameraFocusTarget
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.focusTargetLookingAt
import com.pafoid.skate.engine.ecs.config.EnvironmentPreset
import com.pafoid.skate.engine.render.clouds.CloudLayerComponent
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIImageComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.engine.ui.UiScreenMatch
import org.joml.Vector3f
import org.joml.Vector4f

object ShowcaseClouds {

    const val AREA = "clouds"
    const val SCRIPT = "ShowcaseClouds.lua"

    const val STATION = "[Clouds] Station"
    const val POST = "[Clouds] Shadow post"
    const val CANVAS = "[Clouds] Panel canvas"
    const val STATUS = "CloudsStatus"
    const val CLOSE = "CloudsClose"

    val PRESETS = listOf(
        EnvironmentPreset.CLEAR_DAY, EnvironmentPreset.CLOUDY, EnvironmentPreset.FOGGY, EnvironmentPreset.SUNSET,
    )

    val STRING_KEYS = (listOf("title", "close", "status", "changing", "hint") + PRESETS.map(::suffix))
        .map { "showcase.clouds.$it" }

    private const val POST_HALF_HEIGHT = 2f
    private const val POST_HALF_WIDTH = 0.12f

    private const val EYE_HEIGHT = 1.7f
    private const val EYE_BACK = 16f
    private const val LOOK_UP = 4f

    private const val PANEL_WIDTH = 780f
    private const val PANEL_HEIGHT = 204f
    private const val PANEL_BOTTOM = -64f
    private const val PADDING = 20f
    private const val INNER_WIDTH = PANEL_WIDTH - 2 * PADDING
    private const val GAP = 8f
    private const val BUTTON_FONT = 20f
    private const val FONT = 24f

    fun buttonName(preset: EnvironmentPreset) = "Clouds_${preset.name}"

    private fun suffix(preset: EnvironmentPreset) = preset.name.lowercase()

    fun layer() = CloudLayerComponent().apply { applyPreset(EnvironmentPreset.CLEAR_DAY) }

    fun focusTarget(center: Vector3f): CameraFocusTarget {
        val eye = Vector3f(center).add(0f, EYE_HEIGHT, EYE_BACK)
        val lookAt = Vector3f(center).add(0f, EYE_HEIGHT + LOOK_UP, 0f)
        return focusTargetLookingAt(AREA, eye, lookAt, FeatureShowcase.focusButtonName(AREA))
    }

    fun station(center: Vector3f, assets: String): List<GameObject> {
        val station = GameObject(STATION).addComponent(Transform(Vector3f(center)))
        if (assets.isNotBlank()) station.addComponent(ScriptComponent(assets + "Scripts/" + SCRIPT))
        val post = GameObject(POST)
            .addComponent(
                Transform(
                    Vector3f(center).add(0f, POST_HALF_HEIGHT, 0f),
                    Vector3f(POST_HALF_WIDTH, POST_HALF_HEIGHT, POST_HALF_WIDTH),
                ),
            )
            .addComponent(
                RenderComponent(
                    `3dModel`(EngineDefaults.Models.CUBE), Material(baseColor = Vector4f(0.92f, 0.92f, 0.9f, 1f)),
                ),
            )
        return listOf(station, post)
    }

    fun panel(): GameObject {
        val canvas = GameObject(CANVAS)
            .addComponent(
                UICanvasComponent(sortOrder = 40, visible = false).apply { screenMatch = UiScreenMatch.EXPAND },
            )
        val panel = GameObject("CloudsPanel")
            .addComponent(UIElementComponent().placed(0.5f, 1f, 0f, PANEL_BOTTOM, PANEL_WIDTH, PANEL_HEIGHT))
            .addComponent(UIImageComponent(tint = Vector4f(0.06f, 0.09f, 0.16f, 0.9f)))
        panel.addChild(text("CloudsTitle", "title", 12f, 34f))
        panel.addChild(
            node(CLOSE, PANEL_WIDTH - PADDING - 120f, 12f, 120f, 48f)
                .addComponent(UIButtonComponent("showcase.clouds.close", fontSize = FONT)),
        )
        panel.addChild(text(STATUS, "status", 64f, FONT))
        val width = (INNER_WIDTH - (PRESETS.size - 1) * GAP) / PRESETS.size
        PRESETS.forEachIndexed { i, preset ->
            panel.addChild(
                node(buttonName(preset), PADDING + i * (width + GAP), 104f, width, 48f)
                    .addComponent(UIButtonComponent("showcase.clouds.${suffix(preset)}", fontSize = BUTTON_FONT)),
            )
        }
        panel.addChild(text("CloudsHint", "hint", 162f, BUTTON_FONT))
        return canvas.apply { addChild(panel) }
    }

    private fun text(name: String, key: String, y: Float, size: Float) =
        node(name, PADDING, y, INNER_WIDTH, size + 8f).addComponent(
            UITextComponent("showcase.clouds.$key", listOf("", ""), Vector4f(0.85f, 0.9f, 1f, 1f), size),
        )

    private fun node(name: String, x: Float, y: Float, width: Float, height: Float) =
        GameObject(name).addComponent(UIElementComponent().placed(0f, 0f, x, y, width, height))
}
