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

    /** Backend of the new project's exported games (EDT-43); the editor always uses OpenGL. */
    var graphicsBackend: GraphicsBackend = GraphicsBackend.DEFAULT

    /**
     * EDT-70: copy the engine default assets into the new project (on by default, AST-26 decision 4), or reference
     * them. Applied once when the project is created; the project does not store it (EDT-59 Q2).
     */
    var copyEngineDefaults: Boolean = true

    /** Id of the selected template (EDT-59 §3); Skate Game is preselected. */
    var templateId: String = TemplateRegistry.DEFAULT_ID

    /** Frame cap of the exported game: 0 is uncapped, else [Project.MIN_TARGET_FPS]..[Project.MAX_TARGET_FPS]. */
    var targetFps: Int = 0

    var physicsBackend: PhysicsBackend = PhysicsBackend.BULLET

    /** Optional PNG/JPG splash image; null keeps the engine's. */
    var splashImage: File? = null

    var includeAiFiles: Boolean = false

    var versionControl: Boolean = false

    val template: ProjectTemplate get() = TemplateRegistry.get(templateId) ?: TemplateRegistry.require(TemplateRegistry.DEFAULT_ID)

    /** The wizard's choices as the settings the shared [ProjectCreator] takes. */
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

    /** The last name the wizard suggested (EDT-131); the name stays a suggestion until the user types another. */
    private var suggested: String? = null
    private var suggestedFor: Pair<String, String>? = null

    /** True while the name field holds the wizard's suggestion (or nothing), so a new template may replace it. */
    val nameIsSuggestion: Boolean get() = projectName.isEmpty() || projectName == suggested

    /**
     * EDT-131: the name to put in the field for the chosen template and location, or null to leave the field alone
     * (the user typed their own name, or the suggestion is unchanged). Re-checked only when the template or the
     * location changes.
     */
    /** Re-checks the suggestion on the next [nameSuggestion] (the wizard reopened: a project may now use the name). */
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

    /** `<name>.skateproject` already exists in the target folder: creation is blocked (EDT-59 answer 6). */
    fun projectFileExists(): Boolean =
        isProjectNameValid() && File(getProjectDirectory(), "$projectName.skateproject").exists()

    /** The target folder exists and holds other files: only a warning (EDT-59 decision 3). */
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

    /** What the selected template creates, for the structure preview. */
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
        includeAiFiles = false
        versionControl = false
    }

    fun resetForNewProject() = reset()

    companion object {
        /**
         * EDT-131: each template's suggested project name, a folder name (so not translated). The samples keep the
         * names `skate sample` gives them.
         */
        fun defaultName(templateId: String): String = TemplateRegistry.sampleNames[templateId] ?: when (templateId) {
            SkateGameTemplate.ID -> "SkateGame"
            else -> "MyGame"
        }

        /** [base], or `base2`, `base3`... : the first whose folder does not exist yet in [location]. */
        fun uniqueName(base: String, location: String): String {
            if (location.isBlank()) return base
            val folder = File(location)
            return generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base$it" }.first { !File(folder, it).exists() }
        }
    }
}

private val INVALID_NAME_CHARS = Regex("[<>:\"/\\\\|?*]")
