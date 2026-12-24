package com.pafoid.skate.editor.settings

import com.pafoid.skate.editor.assetimport.osm.OverpassClient
import com.pafoid.skate.editor.data.EditorInputMappings
import com.pafoid.skate.editor.imgui.MaximizeMode
import com.pafoid.skate.editor.imgui.theme.EditorTheme
import com.pafoid.skate.editor.project.ExportPreferences
import com.pafoid.skate.editor.vcs.VcsSettings
import com.pafoid.skate.engine.utils.UnitSystem
import kotlinx.serialization.Serializable
import java.io.File

@Serializable
data class EditorSettings(
    var autoSaveEnabled: Boolean = true,
    var autorSaveIntervalMinutes: Int = 5,
    var language: String = "en",
    var theme: String = EditorTheme.DEFAULT_ID,
    /** UI scale, multiplied with the theme's own font scale; 1 = 100 %. */
    var fontSize: Float = 1.0f,
    var showGamepadOverlay: Boolean = false,
    var showFpsCounter: Boolean = true,
    /** The Game Viewport counter's frame time (ms); with [showFpsCounter] off as well, no counter is drawn. */
    var showFrameTime: Boolean = true,
    var gamepadOverlaySize: Float = 0.12f,
    var gameUiView: GameUiView = GameUiView.ALL,
    var viewportAspect: ViewportAspect = ViewportAspect(),
    var unitSystem: UnitSystem = UnitSystem.METRIC,
    var recentProjects: List<String> = emptyList(),
    var lastOpenedProject: String? = null,
    var loadLastProjectOnStartup: Boolean = true,
    var lastClosedProjectPath: String? = null,
    var editorInputMappings: EditorInputMappings = EditorInputMappings(),
    var completionAutoPopup: Boolean = true,
    var completionDelayMs: Int = 200,
    /** Script editor parameter hints while typing a call's arguments */
    var signatureHelp: Boolean = true,
    var gameJarPath: String? = null,
    var defaultProjectsPath: String? = null,
    /** `blender.exe` for `.blend` import; null finds it on PATH, the file association or Program Files. */
    var blenderPath: String? = null,
    var blenderTimeoutSeconds: Int = DEFAULT_BLENDER_TIMEOUT,
    var blenderImportOnOpen: Boolean = true,
    /** Video to animation: the Python and MediaPipe model used by the mocap adapter. Per machine. */
    var mocap: MocapSettings = MocapSettings(),
    var showTooltips: Boolean = true,
    var gizmoSnap: GizmoSnapSettings = GizmoSnapSettings(),
    var camera: EditorCameraSettings = EditorCameraSettings(),
    var selectionOutline: SelectionOutlineSettings = SelectionOutlineSettings(),
    var appearance: AppearanceSettings = AppearanceSettings(),
    var maximizeMode: MaximizeMode = MaximizeMode.FULL_EDITOR,
    var showToolWindowBars: Boolean = true,
    /** Export wizard choices per project path; build choices, kept out of the `.skateproject`. */
    var exportPreferences: Map<String, ExportPreferences> = emptyMap(),
    /**
     * City from OpenStreetMap: an optional raster tile template (`https://…/{z}/{x}/{y}.png`) replacing the OpenFreeMap
     * vector map, with its mandatory attribution, and the Overpass endpoint.
     */
    var osmTileUrl: String? = null,
    var osmTileAttribution: String? = null,
    var overpassUrl: String = OverpassClient.DEFAULT_ENDPOINT,
    /** `steamcmd.exe` or its folder; null uses the managed install, then PATH. Per machine. */
    var steamCmdPath: String? = null,
    /** Steam build account name. The password is never stored; steamcmd keeps its own login session. */
    var steamUsername: String? = null,
    /** The Android SDK for Android exports; null finds it (ANDROID_HOME, then Android Studio's install). Per machine. */
    var androidSdkPath: String? = null,
    val vcs: VcsSettings = VcsSettings(),
    var importCacheMaxGb: Float = DEFAULT_IMPORT_CACHE_GB,
) {
    val importCacheMaxBytes: Long
        get() = (clampImportCacheGb(importCacheMaxGb).toDouble() * BYTES_PER_GB).toLong()

    companion object {
        const val MIN_UI_SCALE = 0.75f
        const val MAX_UI_SCALE = 2f
        const val DEFAULT_BLENDER_TIMEOUT = 120
        const val MIN_BLENDER_TIMEOUT = 10
        const val MAX_BLENDER_TIMEOUT = 3600
        const val DEFAULT_IMPORT_CACHE_GB = 2f
        const val MIN_IMPORT_CACHE_GB = 0.25f
        const val MAX_IMPORT_CACHE_GB = 100f
        private const val BYTES_PER_GB = 1024L * 1024 * 1024

        fun clampImportCacheGb(gb: Float): Float = gb.coerceIn(MIN_IMPORT_CACHE_GB, MAX_IMPORT_CACHE_GB)
    }

    fun addRecentProject(projectPath: String): EditorSettings {
        val updatedList = mutableListOf<String>()
        updatedList.add(projectPath)
        updatedList.addAll(recentProjects.filter { it != projectPath }.take(4))
        return copy(recentProjects = updatedList)
    }

    /** Drops recent project files that no longer exist (folder or .skateproject deleted or moved). */
    fun withoutMissingRecentProjects(exists: (String) -> Boolean = { File(it).isFile }): EditorSettings =
        copy(recentProjects = recentProjects.filter(exists))
}

@Serializable
data class MocapSettings(
    val pythonPath: String = "python",
    val modelPath: String? = null,
)
