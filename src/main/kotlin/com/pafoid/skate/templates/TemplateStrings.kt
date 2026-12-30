package com.pafoid.skate.templates

import com.pafoid.skate.engine.assets.project.ProjectLayout
import java.io.File

internal class TemplateText(val en: String, val fr: String)

internal object TemplateStrings {
    fun write(assetsDir: File, texts: Map<String, TemplateText>) {
        append(File(assetsDir, ProjectLayout.STRINGS_FILE), texts) { it.en }
        append(File(assetsDir, Instructions.FR_STRINGS_FILE), texts) { it.fr }
    }

    private fun append(file: File, texts: Map<String, TemplateText>, text: (TemplateText) -> String) =
        file.appendText(texts.entries.joinToString("\n", postfix = "\n") { (key, value) -> "$key=${text(value)}" })
}
