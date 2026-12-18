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

/**
 * [ProjectCreator] calls the hooks in order: [writeFiles] (file I/O only, safe off the main thread), then
 * [buildScenes] (main thread in the editor, because prefab textures load), then [configure].
 */
interface ProjectTemplate {
    /** Stable: `skate create --template` and the MCP tools use it. */
    val id: String

    val category: TemplateCategory

    val icon: String

    val nameKey: String get() = "template.$id.name"

    val descriptionKey: String get() = "template.$id.description"

    /** The first is the default scene. */
    val sceneNames: List<String>

    /** Project-relative with `/`, for the structure preview. */
    val ownFiles: List<String> get() = emptyList()

    /** File I/O only. */
    fun writeFiles(ctx: TemplateContext) {}

    /** [prefabs] loads assets in the editor and keeps paths only headless. */
    fun buildScenes(ctx: TemplateContext, prefabs: PrefabsGenerator): List<Scene>

    /** Written to [ProjectActionSet.DEFAULT_PATH], the project's input actions; null keeps the empty default. */
    val inputActions: ProjectActionSet? get() = null

    /** The goal and controls panel [ProjectCreator] adds to the first scene; null shows none. */
    val instructions: TemplateInstructions? get() = null

    /** What the new project's pause menu shows. */
    val pauseMenu: TemplatePauseMenu get() = TemplatePauseMenu.GENERIC

    /** The stock game screens ([TemplateScreens]) each of its scenes ships with; the engine adds none by itself. */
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
