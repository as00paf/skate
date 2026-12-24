package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.data.EditorInputMappings
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.project.ProjectFileReader
import com.pafoid.skate.editor.settings.EditorSettings
import com.pafoid.skate.editor.settings.MocapSettings
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.settings.GraphicsSettings
import com.pafoid.skate.engine.settings.graphicsSettings
import com.pafoid.skate.engine.utils.UnitSystem
import java.io.File

class EditorSettingsManager(
    private val serializer: Serializer,
    private val eventSystem: EventSystem,
    private val logger: LoggerService,
    private val stringManager: StringManager,
    private val editorSettingsFile: File = EditorPaths.file(EditorPaths.SETTINGS_FILE),
) {
    var editorSettings: EditorSettings = EditorSettings()

    var onMsaaChanged: ((samples: Int) -> Unit)? = null

    val recentProjects: List<Project>
        get() = recentProjectPaths().mapNotNull { path -> ProjectFileReader.readOrNull(serializer, File(path)) }.take(5)

    fun lastProjectFile(): File? = recentProjectPaths().firstOrNull()?.let(::File)

    /**
     * A project opened from the launch arguments (EditorLaunch): opening and closing it leave the recent and last
     * project lists as they were, so a scripted run does not change what the next normal start opens. Cleared when it
     * closes, so opening it again from the editor is recorded as usual.
     */
    var transientProjectFile: File? = null

    private fun isTransient(projectPath: String): Boolean {
        val transient = transientProjectFile ?: return false
        return runCatching { File(projectPath).canonicalFile == transient.canonicalFile }.getOrDefault(false)
    }

    /**
     * The recent project files that still exist, newest first. Missing ones (folder or .skateproject deleted or moved)
     * are pruned from the editor settings, which are saved only when something was removed.
     */
    fun recentProjectPaths(): List<String> {
        val pruned = editorSettings.withoutMissingRecentProjects()
        if (pruned.recentProjects.size != editorSettings.recentProjects.size) {
            editorSettings = pruned
            saveSettings()
        }
        return editorSettings.recentProjects
    }

    init {
        eventSystem.subscribe<ProjectEvent.Closed> { event ->
            if (isTransient(event.project.projectPath)) {
                transientProjectFile = null
            } else {
                setLastClosedProjectPath(event.project.projectPath)
            }
        }
        eventSystem.subscribe<ProjectEvent.Opened> { event ->
            if (!isTransient(event.project.projectPath)) addToRecentProjects(event.project.projectPath)
            // The viewport follows the project's graphics settings (post-processing quality too) from the moment it
            // opens, not only after one of them is changed.
            event.project.graphicsSettings().applyToEngine()
        }
        eventSystem.subscribe<ProjectEvent.Created> { event ->
            addToRecentProjects(event.project.projectPath)
            event.project.graphicsSettings().applyToEngine()
        }
    }

    fun loadSettings() {
        try {
            if (!editorSettingsFile.exists()) {
                logger.logEditor("Editor settings file was not found, creating a new one", LogLevel.WARN)
                editorSettingsFile.writeText(serializer.encode(EditorSettings()))
            }
            editorSettings = serializer.decode<EditorSettings>(editorSettingsFile.readText())
            recentProjectPaths()
            logger.logEditor("Engine settings loaded")
        } catch (e: Exception) {
            logger.logEditor("Error loading engine settings: ${e.message}", LogLevel.ERROR)
            editorSettings = EditorSettings()
        }
        GraphicsSettings().applyToEngine()
    }

    fun saveSettings(): Boolean {
        return try {
            editorSettingsFile.writeText(serializer.encode(editorSettings))
            true
        } catch (e: Exception) {
            logger.logEditor("Error saving engine settings: ${e.message}", LogLevel.ERROR)
            false
        }
    }

    fun setLastClosedProjectPath(path: String?) {
        editorSettings.lastClosedProjectPath = path
        saveSettings()
    }

    fun addToRecentProjects(projectPath: String) {
        editorSettings = editorSettings.addRecentProject(projectPath)
        saveSettings()
    }

    fun setLocale(locale: String) {
        editorSettings.language = locale
        stringManager.setLocale(locale)
        saveSettings()
    }

    fun updateEditorSettings(
        gamepadOverlaySize: Float? = null,
        showGamepadOverlay: Boolean? = null,
        unitSystem: UnitSystem? = null,
        language: String? = null,
        theme: String? = null,
        editorInputMappings: EditorInputMappings? = null
    ) {
        editorSettings = editorSettings.copy(
            gamepadOverlaySize = gamepadOverlaySize ?: editorSettings.gamepadOverlaySize,
            showGamepadOverlay = showGamepadOverlay ?: editorSettings.showGamepadOverlay,
            unitSystem = unitSystem ?: editorSettings.unitSystem,
            language = language ?: editorSettings.language,
            theme = theme ?: editorSettings.theme,
            editorInputMappings = editorInputMappings ?: editorSettings.editorInputMappings
        )
        language?.let { stringManager.setLocale(it) }
        saveSettings()
    }

    fun updateAutoSaveSettings(enabled: Boolean? = null, intervalMinutes: Int? = null) {
        editorSettings.autoSaveEnabled = enabled ?: editorSettings.autoSaveEnabled
        editorSettings.autorSaveIntervalMinutes = intervalMinutes ?: editorSettings.autorSaveIntervalMinutes
        saveSettings()
    }

    fun updateCompletionSettings(autoPopup: Boolean, delayMs: Int, signatureHelp: Boolean = editorSettings.signatureHelp) {
        editorSettings.completionAutoPopup = autoPopup
        editorSettings.completionDelayMs = delayMs.coerceIn(0, 2000)
        editorSettings.signatureHelp = signatureHelp
        saveSettings()
    }

    fun updateInputMappings(inputMappings: EditorInputMappings) {
        try {
            editorSettings = editorSettings.copy(editorInputMappings = inputMappings)
            saveSettings()
        } catch (e: Exception) {
            logger.logEditor("Error saving input mappings: ${e.message}", LogLevel.ERROR)
        }
    }

    fun update(change: (EditorSettings) -> EditorSettings) {
        val next = change(editorSettings)
        editorSettings = next.copy(
            fontSize = next.fontSize.coerceIn(EditorSettings.MIN_UI_SCALE, EditorSettings.MAX_UI_SCALE),
            gizmoSnap = next.gizmoSnap.sanitized(),
            camera = next.camera.sanitized(),
            appearance = next.appearance.sanitized(),
            blenderTimeoutSeconds = next.blenderTimeoutSeconds.coerceIn(EditorSettings.MIN_BLENDER_TIMEOUT, EditorSettings.MAX_BLENDER_TIMEOUT),
            blenderPath = next.blenderPath?.trim()?.ifBlank { null },
            defaultProjectsPath = next.defaultProjectsPath?.trim()?.ifBlank { null },
            vcs = next.vcs.sanitized(),
            importCacheMaxGb = EditorSettings.clampImportCacheGb(next.importCacheMaxGb),
        )
        saveSettings()
    }

    fun updateGameJarPath(path: String?) {
        editorSettings = editorSettings.copy(gameJarPath = path?.trim()?.ifEmpty { null })
        saveSettings()
    }

    fun updateAndroidSdkPath(path: String?) {
        editorSettings = editorSettings.copy(androidSdkPath = path?.trim()?.ifEmpty { null })
        saveSettings()
    }

    fun updateMocapSettings(settings: MocapSettings) {
        editorSettings = editorSettings.copy(mocap = settings.copy(
            pythonPath = settings.pythonPath.trim().ifEmpty { "python" },
            modelPath = settings.modelPath?.trim()?.ifEmpty { null },
        ))
        saveSettings()
    }
}

fun savedEditorSettings(
    serializer: Serializer,
    file: File = File(EditorPaths.userDataDir(), EditorPaths.SETTINGS_FILE),
): EditorSettings =
    runCatching { serializer.decode<EditorSettings>(file.readText()) }.getOrDefault(EditorSettings())
