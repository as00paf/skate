package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.data.EditorInputMappings
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.project.Project
import com.pafoid.skate.editor.project.ProjectFileReader
import com.pafoid.skate.editor.settings.EditorSettings
import com.pafoid.skate.editor.settings.GraphicsSettings
import com.pafoid.skate.editor.settings.graphicsSettings
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.utils.UnitSystem
import java.io.File
import com.pafoid.skate.editor.settings.MocapSettings

class EditorSettingsManager(
    private val serializer: Serializer,
    private val eventSystem: EventSystem,
    private val logger: LoggerService,
    private val stringManager: StringManager,
    private val editorSettingsFile: File = EditorPaths.file(EditorPaths.SETTINGS_FILE),
) {
    var editorSettings: EditorSettings = EditorSettings()

    /** Called when MSAA samples change, allowing the editor to recreate the scene frame buffer. */
    var onMsaaChanged: ((samples: Int) -> Unit)? = null

    /**
     * Recent projects that still exist, newest first. The absolute `.skateproject` path kept in the settings is the
     * source of truth for [Project.projectPath] (EDT-41): the file itself stores it project-relative (AST-09).
     */
    val recentProjects: List<Project>
        get() = editorSettings.recentProjects.mapNotNull { path -> ProjectFileReader.readOrNull(serializer, File(path)) }.take(5)

    /** The most recent project file that still exists, as stored in the settings, or null (EDT-41). */
    fun lastProjectFile(): File? = editorSettings.recentProjects.asSequence().map(::File).firstOrNull { it.isFile }

    init {
        eventSystem.subscribe<ProjectEvent.Closed> { event -> setLastClosedProjectPath(event.project.projectPath) }
        eventSystem.subscribe<ProjectEvent.Opened> { event ->
            addToRecentProjects(event.project.projectPath)
            // REN-30 / EDT-120: the viewport follows the project's graphics settings (post-processing quality too)
            // from the moment it opens, not only after one of them is changed.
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

    fun updateCompletionSettings(autoPopup: Boolean, delayMs: Int) {
        editorSettings.completionAutoPopup = autoPopup
        editorSettings.completionDelayMs = delayMs.coerceIn(0, 2000)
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

    /** Applies [change] to the settings and saves them (EDT-57); values are clamped to their editable ranges. */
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
        )
        saveSettings()
    }

    /** The Settings ▸ Show tooltips checkbox and Editor Settings › Interface (EDT-57). */
    fun setShowTooltips(show: Boolean) = update { it.copy(showTooltips = show) }

    /** Stores the export's game jar override ([EditorSettings.gameJarPath]); blank clears it. */
    fun updateGameJarPath(path: String?) {
        editorSettings = editorSettings.copy(gameJarPath = path?.trim()?.ifEmpty { null })
        saveSettings()
    }

    /** Stores the mocap tool setup (ANI-17); a blank model path clears it. */
    fun updateMocapSettings(settings: MocapSettings) {
        editorSettings = editorSettings.copy(mocap = settings.copy(
            pythonPath = settings.pythonPath.trim().ifEmpty { "python" },
            modelPath = settings.modelPath?.trim()?.ifEmpty { null },
        ))
        saveSettings()
    }
}
