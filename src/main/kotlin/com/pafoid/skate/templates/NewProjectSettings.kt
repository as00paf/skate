package com.pafoid.skate.templates

import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.render.rhi.GraphicsBackend
import java.io.File

/** [copyEngineDefaults], [includeAiFiles] and [versionControl] are creation-time actions the project does not store. */
data class NewProjectSettings(
    val template: String = TemplateRegistry.DEFAULT_ID,
    /** 0 is uncapped, else [Project.MIN_TARGET_FPS]..[Project.MAX_TARGET_FPS]. */
    val targetFps: Int = 0,
    val physicsBackend: PhysicsBackend = PhysicsBackend.BULLET,
    val graphicsBackend: GraphicsBackend = GraphicsBackend.DEFAULT,
    val includeAiFiles: Boolean = false,
    /** Null keeps the engine's splash. */
    val splashImage: File? = null,
    /** False references the engine defaults instead of copying them (basic shaders are still copied). */
    val copyEngineDefaults: Boolean = true,
    val versionControl: Boolean = false,
) {
    companion object {
        val SPLASH_EXTENSIONS = setOf("png", "jpg", "jpeg")

        fun isValidTargetFps(fps: Int): Boolean = fps == 0 || fps in Project.MIN_TARGET_FPS..Project.MAX_TARGET_FPS

        fun isValidSplash(file: File?): Boolean = file == null || (file.isFile && file.extension.lowercase() in SPLASH_EXTENSIONS)
    }

    /** Empty when the settings can create a project. */
    fun problems(): List<String> = buildList {
        if (TemplateRegistry.get(template) == null) {
            add("Unknown template '$template' (available: ${TemplateRegistry.ids().joinToString()})")
        }
        if (!isValidTargetFps(targetFps)) {
            add("Target FPS must be 0 (uncapped) or ${Project.MIN_TARGET_FPS}-${Project.MAX_TARGET_FPS}, not $targetFps")
        }
        if (!isValidSplash(splashImage)) add("Splash image must be an existing PNG or JPG file: ${splashImage?.path}")
    }
}
