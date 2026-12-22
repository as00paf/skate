package com.pafoid.skate.engine.assets.video

import java.io.File

/** The user's video folder: `%USERPROFILE%\Videos`, `~/Movies` on macOS, else `$XDG_VIDEOS_DIR` or `~/Videos`. */
fun userVideosDirectory(
    env: (String) -> String? = System::getenv,
    os: String = System.getProperty("os.name").orEmpty(),
    home: String = System.getProperty("user.home").orEmpty(),
): File = when {
    isWindows(os) -> File(folder(env, "USERPROFILE") ?: File(home), "Videos")
    isMac(os) -> File(home, "Movies")
    else -> folder(env, "XDG_VIDEOS_DIR") ?: File(home, "Videos")
}

/**
 * Where [gameName] keeps files it can lose: `%LOCALAPPDATA%\<Game>\Cache`, `~/Library/Caches/<Game>` on macOS, else
 * `$XDG_CACHE_HOME/<Game>` or `~/.cache/<Game>`.
 */
fun gameCacheDirectory(
    gameName: String,
    env: (String) -> String? = System::getenv,
    os: String = System.getProperty("os.name").orEmpty(),
    home: String = System.getProperty("user.home").orEmpty(),
): File {
    val game = gameFolderName(gameName)
    return when {
        isWindows(os) -> File(folder(env, "LOCALAPPDATA") ?: File(home, "AppData/Local"), "$game/Cache")
        isMac(os) -> File(home, "Library/Caches/$game")
        else -> File(folder(env, "XDG_CACHE_HOME") ?: File(home, ".cache"), game)
    }
}

private fun folder(env: (String) -> String?, name: String): File? = env(name)?.takeIf { it.isNotBlank() }?.let(::File)

private fun isWindows(os: String) = os.startsWith("windows", ignoreCase = true)

private fun isMac(os: String) = os.startsWith("mac", ignoreCase = true)
