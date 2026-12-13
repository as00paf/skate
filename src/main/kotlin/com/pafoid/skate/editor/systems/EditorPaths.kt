package com.pafoid.skate.editor.systems

import java.io.File

/** Where the editor keeps per-user files, instead of the working directory: */
object EditorPaths {
    const val OVERRIDE_PROPERTY = "skate.userDataDir"
    const val APP_NAME = "Skate"
    const val PROJECTS_FOLDER = "Skate Projects"

    const val SETTINGS_FILE = "editor.config"
    const val IMGUI_INI = "imgui.ini"
    const val OPEN_WINDOWS_FILE = "imgui.windows"
    const val TOOL_BARS_FILE = "imgui.toolbars"
    const val SEARCH_HISTORY_FILE = "search_history.json"

    fun userDataDir(
        env: Map<String, String> = System.getenv(),
        osName: String = System.getProperty("os.name").orEmpty(),
        home: String = System.getProperty("user.home").orEmpty(),
        override: String? = System.getProperty(OVERRIDE_PROPERTY),
    ): File {
        if (!override.isNullOrBlank()) return File(override)
        val os = osName.lowercase()
        return when {
            os.startsWith("windows") -> File(env["APPDATA"]?.takeIf { it.isNotBlank() } ?: File(home, "AppData/Roaming").path, APP_NAME)
            os.startsWith("mac") -> File(home, "Library/Application Support/$APP_NAME")
            else -> File(env["XDG_CONFIG_HOME"]?.takeIf { it.isNotBlank() } ?: File(home, ".config").path, APP_NAME.lowercase())
        }
    }

    fun defaultProjectsDir(home: String = System.getProperty("user.home").orEmpty()): File {
        val documents = File(home, "Documents")
        return File(if (documents.isDirectory) documents else File(home), PROJECTS_FOLDER)
    }

    fun projectsDir(configured: String?, home: String = System.getProperty("user.home").orEmpty()): File =
        configured?.trim()?.takeIf { it.isNotEmpty() }?.let(::File) ?: defaultProjectsDir(home)

    val dir: File by lazy { userDataDir().also { it.mkdirs() } }

    fun file(name: String): File = File(dir, name)
}
