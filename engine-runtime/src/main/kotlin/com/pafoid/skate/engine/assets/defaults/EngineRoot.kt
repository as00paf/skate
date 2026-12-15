package com.pafoid.skate.engine.assets.defaults

import java.io.File

/**
 * The folder that holds the engine's `assets/` (the engine defaults, the game string tables): the repository root in
 * a checkout, the install folder in an editor distribution (the jars in `<home>/lib/`, beside `<home>/assets/`). Found from
 * where the engine's code was loaded, so the installed `skate` and `skate-mcp` work from any folder. The
 * working directory is only the last resort: in a game's folder it would find the project's own `Assets/` (Windows
 * ignores case).
 */
object EngineRoot {
    /** Overrides the search: `-Dskate.engine.root=<folder>`. */
    const val PROPERTY = "skate.engine.root"

    /** A checkout's root holds this file beside `assets/`. */
    const val REPO_MARKER = "settings.gradle"

    val dir: File by lazy {
        resolve(System.getProperty(PROPERTY), codeSource(), File(System.getProperty("user.dir")))
    }

    /**
     * [configured] when set, else the first ancestor of [codeSource] (a jar or a class folder) with an `assets/`
     * folder that is an install home (the jar sits in its `lib/`) or a checkout ([REPO_MARKER]), else [workingDir].
     */
    fun resolve(configured: String?, codeSource: File?, workingDir: File): File {
        configured?.takeIf { it.isNotBlank() }?.let { return File(it).absoluteFile }
        var dir = codeSource?.absoluteFile?.parentFile
        var child = codeSource?.absoluteFile
        while (dir != null) {
            if (File(dir, EngineDefaults.REPO_ASSETS_DIR).isDirectory) {
                val installHome = child?.name == "lib" && codeSource?.isFile == true
                if (installHome || File(dir, REPO_MARKER).isFile) return dir
            }
            child = dir
            dir = dir.parentFile
        }
        return workingDir.absoluteFile
    }

    private fun codeSource(): File? = runCatching {
        File(EngineRoot::class.java.protectionDomain.codeSource.location.toURI())
    }.getOrNull()
}
