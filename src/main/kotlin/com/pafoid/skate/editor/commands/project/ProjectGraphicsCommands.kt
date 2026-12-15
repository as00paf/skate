package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.render.rhi.GraphicsBackend
import com.pafoid.skate.engine.settings.GraphicsQuality
import com.pafoid.skate.engine.settings.GraphicsSettings
import com.pafoid.skate.engine.settings.ShadowQuality
import com.pafoid.skate.engine.settings.TextureQuality
import com.pafoid.skate.engine.settings.graphicsSettings

/** Sets one of [project]'s graphics settings, then applies the project's settings to the engine (on undo too). */
open class ProjectGraphicsCommand<T>(project: Project, before: T, after: T, write: Project.(T) -> Unit) :
    ProjectSettingCommand<T>(project, before, after, { write(it); graphicsSettings().applyToEngine() })

class SetProjectGraphicsQualityCommand(project: Project, quality: GraphicsQuality) :
    ProjectGraphicsCommand<GraphicsQuality>(project, project.graphicsQuality, quality, { graphicsQuality = it })

class SetProjectMsaaSamplesCommand(project: Project, samples: Int) :
    ProjectGraphicsCommand<Int>(project, project.msaaSamples, samples, { msaaSamples = it })

class SetProjectShadowQualityCommand(project: Project, quality: ShadowQuality) :
    ProjectGraphicsCommand<ShadowQuality>(project, project.shadowQuality, quality, { shadowQuality = it })

class SetProjectTextureQualityCommand(project: Project, quality: TextureQuality) :
    ProjectGraphicsCommand<TextureQuality>(project, project.textureQuality, quality, { textureQuality = it })

/**
 * Sets [project]'s terrain and water LOD overrides: the error scale and the level bias, each null to follow the
 * graphics quality.
 */
class SetProjectLodCommand(project: Project, errorScale: Float?, bias: Int?) : ProjectGraphicsCommand<Pair<Float?, Int?>>(
    project,
    project.lodErrorScale to project.lodBias,
    errorScale?.let(GraphicsSettings::sanitizeLodScale) to bias?.let(GraphicsSettings::sanitizeLodBias),
    { (scale, levelBias) -> lodErrorScale = scale; lodBias = levelBias },
)

class SetGraphicsBackendCommand(project: Project, backend: GraphicsBackend) :
    ProjectSettingCommand<GraphicsBackend>(project, project.graphicsBackend, backend, { graphicsBackend = it })
