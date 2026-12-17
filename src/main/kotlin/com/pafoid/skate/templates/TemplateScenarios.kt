package com.pafoid.skate.templates

import com.pafoid.skate.editor.operations.ScenarioFiles
import java.io.File

/**
 * A template's scenario files (docs/scenarios.md, SMP-12): `skate test <project>` checks the new project out of the
 * box. They are bundled under `/templates/<folder>/scenarios/`, listed one path per line in its [INDEX] (resources
 * cannot be listed from a jar), and copied into `<project>/Scenarios/` with their baseline images.
 */
object TemplateScenarios {
    const val INDEX = "files.txt"

    /** The scenario-relative paths of [folder]'s files, from its index. */
    fun files(folder: String): List<String> {
        val index = "/templates/$folder/scenarios/$INDEX"
        val text = resource(index)?.use { it.bufferedReader().readText() } ?: error("Missing resource $index")
        return text.lines().map(String::trim).filter { it.isNotEmpty() && !it.startsWith("#") }
    }

    /** Copies [folder]'s scenarios into [projectDir]`/Scenarios`; returns the project-relative paths written. */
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
