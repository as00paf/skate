package com.pafoid.skate.editor.ui.windows.rendergraph

import com.pafoid.skate.editor.imgui.data.Theme
import com.pafoid.skate.engine.render.graph.RenderResourceIds
import org.joml.Vector3f

internal object ResourceColors {
    private class Shades(onDark: Int, onLight: Int) {
        val onDark = rgb(onDark)
        val onLight = rgb(onLight)
    }

    private val known = mapOf(
        RenderResourceIds.SHADOW_MAP to Shades(0xC887A8, 0xDA3F9C),
        RenderResourceIds.LOCAL_SHADOW_MAP to Shades(0x52B5F4, 0x248FCC),
        RenderResourceIds.PICKING_IDS to Shades(0x1E7359, 0x3D4900),
        RenderResourceIds.SCENE_COLOR to Shades(0xCDF118, 0xF7511F),
        RenderResourceIds.SCENE_DEPTH to Shades(0x376EF4, 0x1646CA),
        RenderResourceIds.SCENE_COLOR_COPY to Shades(0xCD142A, 0x832A8C),
        RenderResourceIds.SCENE_DEPTH_COPY to Shades(0xA631B1, 0x8567FA),
        RenderResourceIds.CLOUD_LAYER to Shades(0xD7DEEC, 0x796B65),
        RenderResourceIds.CLOUD_SHADOW_MAP to Shades(0x75B333, 0x509A51),
    )
    private val shades = known.values.toList()

    fun of(resource: String, theme: Theme): Vector3f {
        val shade = known[resource] ?: shades[Math.floorMod(resource.hashCode(), shades.size)]
        val background = theme.background
        val light = background.x + background.y + background.z > LIGHT_SUM
        return if (light) shade.onLight else shade.onDark
    }

    private const val LIGHT_SUM = 1.5f

    private fun rgb(hex: Int) = Vector3f((hex shr 16 and 255) / 255f, (hex shr 8 and 255) / 255f, (hex and 255) / 255f)
}
