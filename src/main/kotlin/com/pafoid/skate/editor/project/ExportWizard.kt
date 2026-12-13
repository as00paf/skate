package com.pafoid.skate.editor.project

import com.pafoid.skate.editor.settings.EditorSettings
import com.pafoid.skate.engine.utils.BuildMode
import com.pafoid.skate.engine.utils.ExportArt
import com.pafoid.skate.engine.utils.ExportOptions
import com.pafoid.skate.engine.utils.ExportProgress
import com.pafoid.skate.engine.utils.ExportResult
import com.pafoid.skate.engine.utils.ExportTarget
import com.pafoid.skate.engine.utils.GameLauncher
import com.pafoid.skate.engine.utils.GameJarLocator
import com.pafoid.skate.engine.utils.ProjectExporter
import kotlinx.serialization.Serializable
import java.io.File
import com.pafoid.skate.editor.ui.windows.project.ExportWizardWindow
import com.pafoid.skate.engine.project.Project

/**
 * The export choices remembered for one project: build choices, so they live in the editor's settings keyed by project
 * path, not in the `.skateproject`.
 */
@Serializable
data class ExportPreferences(
    val target: ExportTarget = ExportTarget.WINDOWS,
    val mode: BuildMode = BuildMode.RELEASE,
    val compress: Boolean = true,
    val onlyReferenced: Boolean = true,
    val outputDir: String = "",
    val excludedScenes: Set<String> = emptySet(),
    val launcher: GameLauncher = GameLauncher.EXE,
    val embedPack: Boolean = false,
)

interface ExportMemory {
    fun recall(projectPath: String): ExportPreferences?
    fun remember(projectPath: String, preferences: ExportPreferences)

    object None : ExportMemory {
        override fun recall(projectPath: String): ExportPreferences? = null
        override fun remember(projectPath: String, preferences: ExportPreferences) = Unit
    }

    companion object {
        /** Keeps the preferences in [EditorSettings.exportPreferences]; [update] must save the settings. */
        fun inSettings(settings: () -> EditorSettings, update: ((EditorSettings) -> EditorSettings) -> Unit): ExportMemory =
            object : ExportMemory {
                override fun recall(projectPath: String) = settings().exportPreferences[projectPath]
                override fun remember(projectPath: String, preferences: ExportPreferences) {
                    if (settings().exportPreferences[projectPath] == preferences) return
                    update { it.copy(exportPreferences = it.exportPreferences + (projectPath to preferences)) }
                }
            }
    }
}

class ExportWizard(private val memory: ExportMemory = ExportMemory.None) {
    enum class Phase { EDITING, SAVING, RUNNING, SUCCEEDED, FAILED }

    enum class Issue { INVALID_OUTPUT, GAME_JAR_MISSING, ICON_UNREADABLE }

    var target: ExportTarget = ExportTarget.WINDOWS
    var mode: BuildMode = BuildMode.RELEASE
    var compress: Boolean = true
    var onlyReferenced: Boolean = true
    var launcher: GameLauncher = GameLauncher.EXE

    /** Pack the data inside the game jar; with [GameLauncher.JAR] the build is a single file. */
    var embedPack: Boolean = false

    /** Output folder; blank means `<project>/builds`. */
    var outputDir: String = ""

    /** Absolute paths of the project's scene files, in display order. */
    var scenes: List<String> = emptyList()
        private set
    var defaultScene: String = ""
        private set
    private val excluded = mutableSetOf<String>()
    private var projectPath: String? = null

    var phase: Phase = Phase.EDITING
        private set
    var progress: ExportProgress? = null
        private set
    var result: ExportResult? = null
        private set

    val isBusy: Boolean get() = phase == Phase.SAVING || phase == Phase.RUNNING

    fun load(project: Project, sceneFiles: List<File>) {
        if (project.projectPath != projectPath) {
            projectPath = project.projectPath
            applyPreferences(memory.recall(project.projectPath) ?: ExportPreferences())
            if (!isBusy) reset()
        }
        defaultScene = File(project.defaultScene).absolutePath
        scenes = sceneFiles.map { it.absolutePath }
        excluded.retainAll(scenes.toSet())
    }

    fun isDefaultScene(scene: String): Boolean = File(scene).absolutePath == defaultScene

    fun isIncluded(scene: String): Boolean = isDefaultScene(scene) || scene !in excluded

    fun setIncluded(scene: String, included: Boolean) {
        if (isDefaultScene(scene)) return
        if (included) excluded.remove(scene) else excluded.add(scene)
    }

    val includedSceneCount: Int get() = scenes.count(::isIncluded)

    fun options(project: Project? = null): ExportOptions =
        ExportOptions(target, excluded.toSet(), compress, onlyReferenced, resolvedOutput(project), mode, launcher, embedPack)

    fun preferences(): ExportPreferences = ExportPreferences(target, mode, compress, onlyReferenced, outputDir.trim(), excluded.toSet(), launcher, embedPack)

    private fun applyPreferences(preferences: ExportPreferences) {
        target = preferences.target
        mode = preferences.mode
        compress = preferences.compress
        onlyReferenced = preferences.onlyReferenced
        outputDir = preferences.outputDir
        launcher = preferences.launcher
        embedPack = preferences.embedPack
        excluded.clear()
        excluded += preferences.excludedScenes
    }

    private fun resolvedOutput(project: Project?): String? {
        val text = outputDir.trim().ifBlank { return null }
        val file = File(text)
        if (project == null || file.isAbsolute) return text
        return File(project.getProjectDirectory(), text).path
    }

    fun issues(project: Project, gameJar: File?, art: ExportArt? = null): List<Issue> = buildList {
        // Runs every frame on whatever the user typed: a path the OS rejects (quotes, '<', '|') must not throw.
        val invalid = runCatching { ProjectExporter.validateOutput(project, ProjectExporter.outputDir(project, options(project))) != null }
            .getOrDefault(true)
        if (invalid) add(Issue.INVALID_OUTPUT)
        if (target == ExportTarget.WINDOWS && gameJar?.isFile != true) add(Issue.GAME_JAR_MISSING)
        if (art != null && art.iconPath.isBlank()) add(Issue.ICON_UNREADABLE)
    }

    fun canStart(project: Project, gameJar: File?, art: ExportArt? = null): Boolean = !isBusy && issues(project, gameJar, art).isEmpty()

    /**
     * Remembers the current choices for the loaded project: the dialog calls it every frame, and [ExportMemory] only
     * saves when something changed, so a choice survives Cancel and an editor restart.
     */
    fun remember() {
        projectPath?.let { memory.remember(it, preferences()) }
    }

    fun start() {
        remember()
        phase = Phase.SAVING
        progress = null
        result = null
    }

    fun onProgress(progress: ExportProgress) {
        if (phase == Phase.SUCCEEDED || phase == Phase.FAILED) return
        this.progress = progress
        phase = Phase.RUNNING
    }

    fun onFinished(result: ExportResult) {
        this.result = result
        phase = if (result.success) Phase.SUCCEEDED else Phase.FAILED
    }

    fun reset() {
        phase = Phase.EDITING
        progress = null
        result = null
    }

    companion object {
        /**
         * The game jar search for this editor: next to the editor's own jar or build, then the
         * [EditorSettings.gameJarPath] override, then `-Dskate.gameJar`.
         */
        fun gameJarLocator(configuredPath: () -> String?): GameJarLocator = GameJarLocator(
            editorCodeSource = GameJarLocator.codeSourceOf(ExportWizard::class.java),
            configuredPath = configuredPath,
            editorBuildTime = { GameJarLocator.buildTimeOf(ExportWizard::class.java) },
        )
    }
}
