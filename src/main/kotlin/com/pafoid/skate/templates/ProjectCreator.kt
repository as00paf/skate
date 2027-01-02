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
import com.pafoid.skate.engine.assets.strings.StringTables
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.random.newSeed
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.ui.DEFAULT_GAME_LOCALE
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.ui.gameSettingsFileIn
import org.joml.Vector2i
import java.io.File

class ProjectCreationException(message: String, cause: Throwable? = null) : Exception(message, cause)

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

        fun defaultAuthor(): VcsAuthor {
            val user = System.getProperty("user.name")?.takeIf { it.isNotBlank() } ?: "Skate"
            return VcsAuthor(user, "$user@users.noreply.skate")
        }
    }

    fun problems(name: String, parent: File, settings: NewProjectSettings): List<String> = buildList {
        val wizard = ProjectWizard().apply {
            setProjectName(name)
            setProjectLocation(parent.absolutePath)
        }
        ProjectWizard.nameProblem(name)?.let(::add)
        if (!wizard.isProjectPathValid()) add("Folder '${parent.path}' does not exist or is not writable")
        else if (projectFile(File(parent, name.trim()), name.trim()).exists()) {
            add("Project '${name.trim()}' already exists in ${parent.path}")
        }
        addAll(settings.problems())
    }

    fun prepare(name: String, parent: File, settings: NewProjectSettings): Result<File> = runCatching {
        val problems = problems(name, parent, settings)
        if (problems.isNotEmpty()) throw ProjectCreationException(problems.joinToString("; "))
        val projectName = name.trim()
        val template = TemplateRegistry.require(settings.template)
        val projectDir = File(parent, projectName).absoluteFile.normalize().also { it.mkdirs() }

        val assetsDir = ProjectLayout.create(projectDir)
        listOf(ProjectLayout.STRINGS_FILE, Instructions.FR_STRINGS_FILE).forEach {
            File(assetsDir, it).writeText("project.name=$projectName\n")
        }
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

    fun finish(projectDir: File, name: String, settings: NewProjectSettings, prefabs: PrefabsGenerator): Result<Project> =
        runCatching {
            val projectName = name.trim()
            val template = TemplateRegistry.require(settings.template)
            val ctx = TemplateContext(projectDir, projectName, settings)
            val files = ProjectFiles(serializer, ctx.projectDir)
            prefabs.projectAssetsDir = ctx.assetsDir.absolutePath + File.separator

            val scenes = files.inProject {
                template.buildScenes(ctx, prefabs).also { built ->
                    val shown = built.filter { it.name in template.instructionScenes }
                    template.instructions?.let { addInstructions(ctx, shown, it) }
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
                supportedLanguages = languagesOf(ctx.assetsDir),
                startupLanguage = "",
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

    private fun languagesOf(assetsDir: File): List<String> {
        val table = File(ProjectLayout.STRINGS_FILE).nameWithoutExtension
        val translations = assetsDir.list().orEmpty().map { it.removeSuffix(".properties") }
            .filter { it.startsWith("${table}_") && StringTables.isLocalized(it) }
        return listOf(DEFAULT_GAME_LOCALE) + translations.map { it.substringAfterLast('_') }.sorted()
    }

    private fun writeInstructions(projectDir: File, assetsDir: File, instructions: TemplateInstructions) {
        instructions.writeScript(assetsDir)
        instructions.writeStrings(assetsDir)
        val file = File(projectDir, ProjectActionSet.DEFAULT_PATH).apply { parentFile.mkdirs() }
        val current = file.takeIf { it.isFile }?.let { ProjectActionSet.fromJson(it.readText()) } ?: ProjectActionSet()
        file.writeText(instructions.withToggle(current).toJson())
    }

    private fun addInstructions(ctx: TemplateContext, scenes: List<Scene>, instructions: TemplateInstructions) {
        val script = File(ctx.assetsDir, "Scripts/${Instructions.SCRIPT_FILE}").absolutePath
        scenes.forEach {
            it.addChild(instructions.canvas())
            it.addChild(instructions.controller(script))
        }
    }

    private fun writePauseMenu(projectDir: File, menu: TemplatePauseMenu) {
        GameSettingsStore(gameSettingsFileIn(projectDir), LoggerService()).update {
            it.copy(hiddenEntries = menu.hiddenEntries, hiddenOptions = menu.hiddenOptions)
        }
    }

    private fun copySplash(projectDir: File, source: File): File =
        splashTarget(projectDir, source).also { if (!it.exists()) source.copyTo(it) }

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
