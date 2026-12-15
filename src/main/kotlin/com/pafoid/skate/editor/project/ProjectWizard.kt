package com.pafoid.skate.editor.project

import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.render.rhi.GraphicsBackend
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectTemplate
import com.pafoid.skate.templates.SkateGameTemplate
import com.pafoid.skate.templates.TemplateRegistry
import java.io.File
import com.pafoid.skate.templates.ProjectCreator
import com.pafoid.skate.engine.project.Project

class ProjectWizard {

    var projectName: String = ""
        private set

    var projectPath: String = ""
        private set

    /** Backend of the new project's exported games; the editor always uses OpenGL. */
    var graphicsBackend: GraphicsBackend = GraphicsBackend.DEFAULT

    var copyEngineDefaults: Boolean = true

    var templateId: String = TemplateRegistry.DEFAULT_ID

    /** Frame cap of the exported game: 0 is uncapped, else [Project.MIN_TARGET_FPS]..[Project.MAX_TARGET_FPS]. */
    var targetFps: Int = 0

    var physicsBackend: PhysicsBackend = PhysicsBackend.BULLET

    var splashImage: File? = null

    /** On by default (docs/design/CLI-5.md): the AI kit costs nothing to a user who does not use coding agents. */
    var includeAiFiles: Boolean = true

    var versionControl: Boolean = false

    val template: ProjectTemplate get() = TemplateRegistry.get(templateId) ?: TemplateRegistry.require(TemplateRegistry.DEFAULT_ID)

    fun settings(): NewProjectSettings = NewProjectSettings(
        template = templateId,
        targetFps = targetFps,
        physicsBackend = physicsBackend,
        graphicsBackend = graphicsBackend,
        includeAiFiles = includeAiFiles,
        splashImage = splashImage,
        copyEngineDefaults = copyEngineDefaults,
        versionControl = versionControl,
    )

    fun setProjectName(name: String) {
        projectName = name.trim()
    }

    private var suggested: String? = null
    private var suggestedFor: Pair<String, String>? = null

    val nameIsSuggestion: Boolean get() = projectName.isEmpty() || projectName == suggested

    /**
     * The name to put in the field for the chosen template and location, or null to leave the field alone (the user
     * typed their own name, or the suggestion is unchanged).
     */
    fun recheckSuggestion() {
        suggestedFor = null
    }

    fun nameSuggestion(): String? {
        if (!nameIsSuggestion) return null
        val key = templateId to projectPath
        if (key == suggestedFor && projectName == suggested) return null
        suggestedFor = key
        val name = uniqueName(defaultName(templateId), projectPath)
        suggested = name
        projectName = name
        return name
    }

    fun setProjectLocation(path: String) {
        projectPath = path.trim()
    }

    fun canCreate(): Boolean {
        return isProjectNameValid() && isProjectPathValid() && !projectFileExists() &&
            NewProjectSettings.isValidTargetFps(targetFps) && NewProjectSettings.isValidSplash(splashImage)
    }

    /** `<name>.skateproject` already exists in the target folder: creation is blocked. */
    fun projectFileExists(): Boolean =
        isProjectNameValid() && File(getProjectDirectory(), "$projectName.skateproject").exists()

    /** The target folder exists and holds other files: only a warning. */
    fun isTargetFolderNonEmpty(): Boolean =
        isProjectNameValid() && !projectFileExists() && getProjectDirectory().list()?.isNotEmpty() == true

    fun isTargetFpsValid(): Boolean = NewProjectSettings.isValidTargetFps(targetFps)

    fun isSplashValid(): Boolean = NewProjectSettings.isValidSplash(splashImage)

    fun isProjectNameValid(): Boolean {
        if (projectName.isBlank()) return false
        return !INVALID_NAME_CHARS.containsMatchIn(projectName)
    }

    fun isProjectPathValid(): Boolean {
        if (projectPath.isBlank()) return false

        val folder = File(projectPath)
        return folder.exists() && folder.isDirectory && folder.canWrite()
    }

    fun getProjectFilePath(): String {
        return File(projectPath, "$projectName.skateproject").absolutePath
    }

    fun getProjectDirectory(): File {
        return File(projectPath, projectName)
    }

    fun getProjectStructureItems(): List<ProjectStructureItem> = template.structure(projectName.ifBlank { "Project" })

    fun reset() {
        projectName = ""
        suggested = null
        suggestedFor = null
        projectPath = ""
        templateId = TemplateRegistry.DEFAULT_ID
        targetFps = 0
        physicsBackend = PhysicsBackend.BULLET
        splashImage = null
        includeAiFiles = true
        versionControl = false
    }

    fun resetForNewProject() = reset()

    companion object {
        /** Each template's suggested project name, a folder name (so not translated). */
        fun defaultName(templateId: String): String = TemplateRegistry.sampleNames[templateId] ?: when (templateId) {
            SkateGameTemplate.ID -> "SkateGame"
            else -> "MyGame"
        }

        fun uniqueName(base: String, location: String): String {
            if (location.isBlank()) return base
            val folder = File(location)
            return generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base$it" }.first { !File(folder, it).exists() }
        }
    }
}

private val INVALID_NAME_CHARS = Regex("[<>:\"/\\\\|?*]")
