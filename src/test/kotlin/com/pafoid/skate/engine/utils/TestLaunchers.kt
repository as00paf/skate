package com.pafoid.skate.engine.utils

import java.io.File

/** [LauncherBuilder]s for export tests, so no test starts `jpackage` (AST-31). */
object TestLaunchers {
    /** No JDK `jpackage`: the export falls back to the game jar and `run-game.bat`. */
    val unavailable = LauncherBuilder { _, _ -> LauncherResult.Unavailable(listOf(File("nowhere/bin/jpackage.exe"))) }

    /** Writes a placeholder of jpackage's layout (`<name>.exe`, `app/`, `runtime/`) and records each request in [calls]. */
    fun fakeExe(calls: MutableList<LauncherRequest> = mutableListOf(), iconApplied: Boolean = true) = LauncherBuilder { request, onProgress ->
        calls += request
        onProgress(0.5f)
        JPackageLauncher.removeLauncher(request.outputDir)
        val name = JPackageLauncher.exeName(request.name)
        val app = File(request.outputDir, JPackageLauncher.APP_DIR).apply { mkdirs() }
        File(app, JPackageLauncher.APP_MARKER).writeText("<jpackage-state/>")
        request.jar.copyTo(File(app, ProjectExporter.GAME_JAR), overwrite = true)
        File(request.outputDir, "${JPackageLauncher.RUNTIME_DIR}/bin").mkdirs()
        val exe = File(request.outputDir, "$name.exe").apply { writeText("exe") }
        onProgress(1f)
        LauncherResult.Built(exe, iconApplied)
    }
}
