package com.pafoid.skate.templates

import com.pafoid.skate.editor.project.EngineAssetCopier
import com.pafoid.skate.editor.project.ProjectWizard
import com.pafoid.skate.editor.vcs.JGitVcsService
import com.pafoid.skate.editor.vcs.VcsAuthor
import com.pafoid.skate.editor.vcs.VcsService
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.random.newSeed
import com.pafoid.skate.engine.input.InputMappings
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.ui.gameSettingsFileIn
import org.joml.Vector2i
import java.io.File

class ProjectCreationException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * The editor, the CLI and the MCP server all go through [prepare] then [finish], so they cannot drift. [prepare] only
 * writes files and is safe on a background thread; [finish] builds the scenes (main thread in the editor).
 */
class ProjectCreator(
    private val serializer: Serializer,
    private val copier: EngineAssetCopier = EngineAssetCopier(),
    private val vcsFor: (File) -> VcsService = { JGitVcsService(it) },
    private val author: () -> VcsAuthor = ::defaultAuthor,
) {
    companion object {
        const val SPLASH_NAME = "splash"
        const val FIRST_COMMIT_MESSAGE = "Create project from the %s template"

        fun projectFile(projectDir: File, name: String): File = File(projectDir, "$name.skateproject")

        /**
         * A template that set [InputMappings.actionsPath] keeps its path and its file; otherwise the project points at
         * [ProjectActionSet.DEFAULT_PATH], written empty if missing, so Key Bindings always has a file to edit.
         */
        fun ensureInputActions(projectDir: File, project: Project) {
            val mappings = project.gameplaySettings.inputMappings
            val path = mappings.actionsPath?.takeIf { it.isNotBlank() }
                ?: ProjectActionSet.DEFAULT_PATH.also { mappings.actionsPath = it }
            val file = File(projectDir, path)
            if (!file.exists()) {
                file.parentFile?.mkdirs()
                file.writeText(ProjectActionSet().toJson())
            }
        }

        /** The OS user, like the VCS panel's fallback when Git has no `user.name`. */
        fun defaultAuthor(): VcsAuthor {
            val user = System.getProperty("user.name")?.takeIf { it.isNotBlank() } ?: "Skate"
            return VcsAuthor(user, "$user@users.noreply.skate")
        }
    }

    /** Empty when the project can be created. */
    fun problems(name: String, parent: File, settings: NewProjectSettings): List<String> = buildList {
        val wizard = ProjectWizard().apply {
            setProjectName(name)
            setProjectLocation(parent.absolutePath)
        }
        if (!wizard.isProjectNameValid()) add("Invalid project name '$name'")
        if (!wizard.isProjectPathValid()) add("Folder '${parent.path}' does not exist or is not writable")
        else if (projectFile(File(parent, name.trim()), name.trim()).exists()) {
            add("Project '${name.trim()}' already exists in ${parent.path}")
        }
        addAll(settings.problems())
    }

    /** Background-safe: file I/O only. */
    fun prepare(name: String, parent: File, settings: NewProjectSettings): Result<File> = runCatching {
        val problems = problems(name, parent, settings)
        if (problems.isNotEmpty()) throw ProjectCreationException(problems.joinToString("; "))
        val projectName = name.trim()
        val template = TemplateRegistry.require(settings.template)
        val projectDir = File(parent, projectName).absoluteFile.normalize().also { it.mkdirs() }

        val assetsDir = ProjectLayout.create(projectDir)
        File(assetsDir, ProjectLayout.STRINGS_FILE).writeText("project.name=$projectName\n")
        copier.copyEngineDefaults(projectDir, copyAll = settings.copyEngineDefaults).onFailure { e ->
            throw ProjectCreationException(
                "Could not copy the engine assets into ${projectDir.path} (run from the engine folder): ${e.message}", e,
            )
        }
        template.writeFiles(TemplateContext(projectDir, projectName, settings))
        template.inputActions?.let { actions ->
            File(projectDir, ProjectActionSet.DEFAULT_PATH).apply { parentFile.mkdirs() }.writeText(actions.toJson())
        }
        template.instructions?.let { writeInstructions(projectDir, assetsDir, it) }
        writePauseMenu(projectDir, template.pauseMenu)
        settings.splashImage?.let { copySplash(projectDir, it) }
        if (settings.includeAiFiles) AiKit.write(projectDir, projectName, template.id)
        projectDir
    }

    /** The returned [Project] holds absolute paths; the written file holds them project-relative. */
    fun finish(projectDir: File, name: String, settings: NewProjectSettings, prefabs: PrefabsGenerator): Result<Project> =
        runCatching {
            val projectName = name.trim()
            val template = TemplateRegistry.require(settings.template)
            val ctx = TemplateContext(projectDir, projectName, settings)
            val files = ProjectFiles(serializer, ctx.projectDir)
            prefabs.projectAssetsDir = ctx.assetsDir.absolutePath + File.separator

            val scenes = files.inProject {
                template.buildScenes(ctx, prefabs).also { built ->
                    template.instructions?.let { addInstructions(ctx, built, it) }
                    built.forEach { TemplateScreens.addTo(it, template.screens) }
                }
            }
            if (scenes.isEmpty()) throw ProjectCreationException("Template '${template.id}' built no scene")
            val scenesDir = ctx.scenesDir.also { it.mkdirs() }
            val scenePaths = scenes.map { files.writeScene(scenesDir, it.name, it).path }

            val project = Project(
                name = projectName,
                projectPath = projectFile(ctx.projectDir, projectName).path,
                iconPath = EngineDefaults.Textures.APP_ICON,
                defaultScene = scenePaths.first(),
                scenesPath = scenePaths,
                resolution = Vector2i(1920, 1080),
                graphicsBackend = settings.graphicsBackend,
                physicsBackend = settings.physicsBackend,
                targetFps = settings.targetFps,
                splashPath = settings.splashImage?.let { splashTarget(ctx.projectDir, it) }?.takeIf { it.isFile }?.path.orEmpty(),
                randomSeed = newSeed(),
            )
            template.configure(project)
            ensureInputActions(ctx.projectDir, project)
            files.writeProject(project)
            if (settings.versionControl) {
                vcsFor(ctx.projectDir).init(author(), FIRST_COMMIT_MESSAGE.format(template.id))
            }
            project
        }

    fun create(name: String, parent: File, settings: NewProjectSettings, prefabs: PrefabsGenerator): Result<Project> =
        prepare(name, parent, settings).mapCatching { dir -> finish(dir, name, settings, prefabs).getOrThrow() }

    /** The panel's script and text, and its toggle added to the project's actions (the template's own file included). */
    private fun writeInstructions(projectDir: File, assetsDir: File, instructions: TemplateInstructions) {
        instructions.writeScript(assetsDir)
        instructions.writeStrings(assetsDir)
        val file = File(projectDir, ProjectActionSet.DEFAULT_PATH).apply { parentFile.mkdirs() }
        val current = file.takeIf { it.isFile }?.let { ProjectActionSet.fromJson(it.readText()) } ?: ProjectActionSet()
        file.writeText(instructions.withToggle(current).toJson())
    }

    private fun addInstructions(ctx: TemplateContext, scenes: List<Scene>, instructions: TemplateInstructions) {
        val scene = scenes.firstOrNull() ?: return
        scene.addChild(instructions.canvas())
        scene.addChild(instructions.controller(File(ctx.assetsDir, "Scripts/${Instructions.SCRIPT_FILE}").absolutePath))
    }

    private fun writePauseMenu(projectDir: File, menu: TemplatePauseMenu) {
        GameSettingsStore(gameSettingsFileIn(projectDir), LoggerService()).update {
            it.copy(hiddenEntries = menu.hiddenEntries, hiddenOptions = menu.hiddenOptions)
        }
    }

    /** Copies [source] to [splashTarget] unless an identical copy is already there. */
    private fun copySplash(projectDir: File, source: File): File =
        splashTarget(projectDir, source).also { if (!it.exists()) source.copyTo(it) }

    /**
     * `splash_2`, `_3`... when a different file holds the name. An identical file is reused, so [finish] finds the copy
     * [prepare] made.
     */
    private fun splashTarget(projectDir: File, source: File): File {
        val dir = ProjectLayout.typeDir(projectDir, AssetFolder.TEXTURES).also { it.mkdirs() }
        val ext = source.extension.lowercase()
        val bytes = source.readBytes()
        var target = File(dir, "$SPLASH_NAME.$ext")
        var n = 2
        while (target.exists() && !target.readBytes().contentEquals(bytes)) target = File(dir, "${SPLASH_NAME}_${n++}.$ext")
        return target
    }
}
