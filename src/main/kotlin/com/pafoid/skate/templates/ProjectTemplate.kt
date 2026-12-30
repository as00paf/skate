package com.pafoid.skate.templates

import com.pafoid.skate.editor.project.ItemType
import com.pafoid.skate.editor.project.ProjectStructureItem
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.ui.UiKind
import java.io.File

interface ProjectTemplate {
    val id: String

    val category: TemplateCategory

    val icon: String

    val nameKey: String get() = "template.$id.name"

    val descriptionKey: String get() = "template.$id.description"

    val sceneNames: List<String>

    val ownFiles: List<String> get() = emptyList()

    fun writeFiles(ctx: TemplateContext) {}

    fun buildScenes(ctx: TemplateContext, prefabs: PrefabsGenerator): List<Scene>

    val inputActions: ProjectActionSet? get() = null

    val instructions: TemplateInstructions? get() = null

    val instructionScenes: List<String> get() = sceneNames.take(1)

    val pauseMenu: TemplatePauseMenu get() = TemplatePauseMenu.GENERIC

    val screens: Set<UiKind> get() = setOf(UiKind.PAUSE_MENU)

    fun configure(project: Project) {}

    fun structure(projectName: String): List<ProjectStructureItem> = buildList {
        add(ProjectStructureItem("${ProjectLayout.ASSETS_DIR}/", ItemType.DIRECTORY))
        ownFiles.sorted().forEach { add(ProjectStructureItem("  ${it.removePrefix("${ProjectLayout.ASSETS_DIR}/")}", ItemType.FILE)) }
        add(ProjectStructureItem("${ProjectLayout.SCENES_DIR}/", ItemType.DIRECTORY))
        sceneNames.forEach { add(ProjectStructureItem("  $it.scene", ItemType.FILE)) }
        add(ProjectStructureItem("${ProjectLayout.BUILDS_DIR}/", ItemType.DIRECTORY))
        add(ProjectStructureItem("$projectName.skateproject", ItemType.FILE))
    }
}

enum class TemplateCategory { EMPTY, GAME, SAMPLE }

class TemplateContext(
    projectDir: File,
    val projectName: String,
    val settings: NewProjectSettings,
) {
    val projectDir: File = projectDir.absoluteFile.normalize()
    val assetsDir: File get() = ProjectLayout.assetsDir(projectDir)
    val scenesDir: File get() = ProjectLayout.scenesDir(projectDir)
}
