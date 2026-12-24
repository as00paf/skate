package com.pafoid.skate.editor.project

import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.render.rhi.GraphicsBackend
import com.pafoid.skate.engine.utils.isValidFolderName
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectTemplate
import com.pafoid.skate.templates.SkateGameTemplate
import com.pafoid.skate.templates.TemplateRegistry
import java.io.File
import java.nio.file.Files

class ProjectWizard {

    var projectName: String = ""
        private set

    var projectPath: String = ""
        private set

    var graphicsBackend: GraphicsBackend = GraphicsBackend.DEFAULT

    var copyEngineDefaults: Boolean = true

    var templateId: String = TemplateRegistry.DEFAULT_ID

    var targetFps: Int = 0

    var physicsBackend: PhysicsBackend = PhysicsBackend.BULLET

    var splashImage: File? = null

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

    fun projectFileExists(): Boolean =
        isProjectNameValid() && File(getProjectDirectory(), "$projectName.skateproject").exists()

    fun isTargetFolderNonEmpty(): Boolean =
        isProjectNameValid() && !projectFileExists() && getProjectDirectory().list()?.isNotEmpty() == true

    fun isTargetFpsValid(): Boolean = NewProjectSettings.isValidTargetFps(targetFps)

    fun isSplashValid(): Boolean = NewProjectSettings.isValidSplash(splashImage)

    fun isProjectNameValid(): Boolean = nameProblem(projectName) == null

    fun isProjectPathValid(): Boolean = projectPath.isNotBlank() && locationProblem() == null

    fun locationProblem(): String? {
        val folder = File(projectPath)
        val project = getProjectDirectory()
        return when {
            !folder.exists() -> "wizard.project.folder_not_exist"
            !folder.isDirectory -> "wizard.project.not_directory"
            !Files.isWritable(folder.toPath()) -> "wizard.project.not_writable"
            isProjectNameValid() && project.isDirectory && !Files.isWritable(project.toPath()) ->
                "wizard.project.not_writable"
            else -> null
        }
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

    companion object {
        fun defaultName(templateId: String): String = TemplateRegistry.sampleNames[templateId] ?: when (templateId) {
            SkateGameTemplate.ID -> "SkateGame"
            else -> "MyGame"
        }

        fun nameProblem(name: String): String? =
            if (isValidFolderName(name.trim())) null else "Invalid project name '$name' (not a valid folder name)"

        fun uniqueName(base: String, location: String): String {
            if (location.isBlank()) return base
            val folder = File(location)
            return generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base$it" }.first { !File(folder, it).exists() }
        }
    }
}
