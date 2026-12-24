package com.pafoid.skate.editor.systems

import java.io.File

object ScreenshotFolder {
    const val NAME = "Screenshots"

    fun resolve(projectDir: File?, userDataDir: () -> File = { EditorPaths.dir }): File =
        File(projectDir ?: userDataDir(), NAME).absoluteFile
}
