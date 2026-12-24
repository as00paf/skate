package com.pafoid.skate.templates

import com.pafoid.skate.editor.operations.ScenarioFiles
import java.io.File

object TemplateScenarios {
    const val INDEX = "files.txt"

    fun files(folder: String): List<String> {
        val index = "/templates/$folder/scenarios/$INDEX"
        val text = resource(index)?.use { it.bufferedReader().readText() } ?: error("Missing resource $index")
        return text.lines().map(String::trim).filter { it.isNotEmpty() && !it.startsWith("#") }
    }

    fun write(folder: String, projectDir: File): List<String> = files(folder).map { path ->
        val resource = "/templates/$folder/scenarios/$path"
        val target = File(projectDir, "${ScenarioFiles.DIR}/$path")
        target.parentFile.mkdirs()
        val source = resource(resource) ?: error("Missing resource $resource")
        source.use { input -> target.outputStream().use { input.copyTo(it) } }
        "${ScenarioFiles.DIR}/$path"
    }

    private fun resource(path: String) = TemplateScenarios::class.java.getResourceAsStream(path)
}
