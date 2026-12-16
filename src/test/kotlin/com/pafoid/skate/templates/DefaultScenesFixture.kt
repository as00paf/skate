package com.pafoid.skate.templates

import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.project.Project
import java.io.File

/** What `PrefabsGenerator.createDefaultScenes` used to give a new project. */
fun PrefabsGenerator.createDefaultScenes(serializer: Serializer, scenesDir: File): List<Scene> {
    val projectDir = scenesDir.absoluteFile.parentFile
    val ctx = TemplateContext(projectDir, projectDir.name, NewProjectSettings())
    val files = ProjectFiles(serializer, projectDir)
    scenesDir.mkdirs()
    return files.inProject {
        listOf(SkateGameTemplate, FeatureShowcaseTemplate).flatMap { it.buildScenes(ctx, this) }
    }.onEach { files.writeScene(scenesDir, it.name, it) }
}

fun ProjectManager.createWithShowcase(
    engine: Engine, serializer: Serializer, name: String, parent: File, settings: NewProjectSettings = NewProjectSettings(),
): Result<Project> {
    val created = createProject(name, parent, settings)
    if (created.isFailure) return created
    val project = created.getOrThrow()
    val projectDir = project.getProjectDirectory()
    val ctx = TemplateContext(projectDir, name, settings)
    addShowcaseFiles(ctx)
    val files = ProjectFiles(serializer, projectDir)
    val showcase = files.inProject { FeatureShowcaseTemplate.buildScenes(ctx, engine.prefabsGenerator) }.single()
    val path = files.writeScene(ctx.scenesDir, showcase.name, showcase).path
    files.writeProject(project.copy(scenesPath = project.scenesPath + path))
    closeProject()
    return if (openProjectFile(project.getProjectFile())) Result.success(currentProject!!)
    else Result.failure(IllegalStateException("could not reopen $name"))
}

/**
 * Writes the Feature Showcase's files into a project that already exists. Its actions are merged into the project's
 * actions file, not written over it, so the project keeps its own actions (the instructions toggle among them).
 */
fun addShowcaseFiles(ctx: TemplateContext) {
    val file = File(ctx.projectDir, ProjectActionSet.DEFAULT_PATH)
    val before = file.takeIf { it.isFile }?.let { ProjectActionSet.fromJson(it.readText()) } ?: ProjectActionSet()
    FeatureShowcaseTemplate.writeFiles(ctx)
    val showcase = ProjectActionSet.fromJson(file.readText())
    val merged = showcase.contexts.fold(showcase.actions.fold(before) { set, a -> set.withAction(a) }) { set, c -> set.withContext(c) }
    file.writeText(merged.toJson())
}
