package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import com.pafoid.skate.engine.settings.GraphicsSettings
import com.pafoid.skate.engine.settings.graphicsSettings

enum class CaptureQuality {
    MEDIUM,
    PROJECT,
    ;

    fun graphics(project: Project): CaptureGraphics = when (this) {
        MEDIUM -> CaptureGraphics(GraphicsSettings(), PostProcessQuality.MEDIUM)
        PROJECT -> project.graphicsSettings().let { CaptureGraphics(it, it.postProcessQuality) }
    }

    companion object {
        const val NAME = "quality"

        val param = OpParam(
            NAME, OpParamType.STRING, required = false,
            doc = "medium: the same graphics whatever the project's settings, so pictures stay comparable; project: " +
                "the project's own graphics quality, shadows, textures and LOD, saved or not (default medium)",
        )

        fun of(text: String?): CaptureQuality = if (text == null) {
            MEDIUM
        } else {
            entries.firstOrNull { it.name.equals(text, ignoreCase = true) }
                ?: throw OpFailure("'$NAME' must be medium or project, not '$text'")
        }
    }
}

data class CaptureGraphics(val settings: GraphicsSettings, val postProcess: PostProcessQuality) {
    fun applyToEngine() {
        settings.applyToEngine()
        PostProcessConfig.shared.quality = postProcess
    }
}
