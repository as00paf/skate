package com.pafoid.skate.editor.project

import com.pafoid.skate.engine.assets.project.ProjectLayout
import java.io.File

object UserFiles {
    const val DIR = "${ProjectLayout.HIDDEN_DIR}/user"
    private const val IGNORE_EVERYTHING = "*\n"

    fun file(projectDir: File, name: String): File = File(projectDir, "$DIR/$name")

    fun write(file: File, text: String) {
        val ignore = file.resolveSibling(".gitignore")
        if (!ignore.exists()) {
            ignore.parentFile.mkdirs()
            ignore.writeText(IGNORE_EVERYTHING)
        }
        file.writeText(text)
    }
}
