package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.project.ProjectFileReader
import com.pafoid.skate.engine.assets.pack.FileChannelPackSource
import com.pafoid.skate.engine.assets.pack.PackIndexStats
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.physics3d.BodyProblems
import com.pafoid.skate.engine.utils.Atlas
import com.pafoid.skate.templates.AiKitUpdater
import kotlinx.serialization.json.jsonObject
import java.io.File

data class ValidationReport(val errors: List<String>, val warnings: List<String>, val sceneCount: Int) {
    val isValid get() = errors.isEmpty()
}

fun validateProject(projectFile: File, requestedAssets: List<String> = emptyList()): ValidationReport {
    val errors = mutableListOf<String>()
    val warnings = mutableListOf<String>()
    val dir = projectFile.absoluteFile.parentFile
    val serializer = Serializer(AssetPaths().apply { projectRoot = dir })
    val project = try {
        ProjectFileReader.read(serializer, projectFile)
    } catch (e: Exception) {
        return ValidationReport(listOf("Could not read project ${projectFile.path}: ${e.message}"), emptyList(), 0)
    }

    if (project.name.isBlank()) errors += "Project name is blank"
    if (!ProjectLayout.assetsDir(dir).isDirectory) warnings += "Missing ${ProjectLayout.ASSETS_DIR} folder"
    ProjectLayout.duplicateAssetFolders(dir).forEach { warnings += "Duplicate assets folder: ${it.relativeTo(dir).path}" }
    if (project.scenesPath.isEmpty()) errors += "Project has no scenes"

    val missingAssets = MissingAssets(serializer.assetPaths, dir)
    val sceneFiles = project.scenesPath.map { locateScene(it, dir) }
    sceneFiles.forEachIndexed { i, file ->
        if (!file.exists()) {
            errors += "Scene file not found: ${project.scenesPath[i]}"
            return@forEachIndexed
        }
        try {
            val text = file.readText()
            val scene = serializer.decodeFile<Scene>(FileKind.SCENE, text)
            BodyProblems.inScene(scene).forEach { errors += "Scene ${scene.name}: $it" }
            missingAssets.addScene(scene.name, serializer.json.parseToJsonElement(text).jsonObject)
        } catch (e: Exception) {
            errors += "Scene ${file.name} is not valid: ${e.message?.lineSequence()?.firstOrNull()}"
        }
    }

    val defaultScene = locateScene(project.defaultScene, dir)
    if (!defaultScene.exists()) errors += "Default scene not found: ${project.defaultScene}"
    else if (sceneFiles.none { it.name == defaultScene.name }) warnings += "Default scene is not listed in scenesPath"
    orphanSceneFiles(dir, sceneFiles).forEach {
        val path = it.relativeTo(dir).invariantSeparatorsPath
        warnings += "Scene file $path is not in the project's scene list, so the project never opens it: " +
            "add it with `project.addScene` or delete it"
    }
    missingAssets.addRequested(requestedAssets)
    warnings += missingAssets.warnings()
    AiKitUpdater.staleWarning(dir)?.let { warnings += it }

    return ValidationReport(errors, warnings, sceneFiles.count { it.exists() })
}

internal fun orphanSceneFiles(projectDir: File, listed: List<File>): List<File> {
    val known = listed.map { it.absoluteFile.normalize() }.toSet()
    return ProjectLayout.scenesDir(projectDir).walkTopDown()
        .filter { it.isFile && it.extension == "scene" && it.absoluteFile.normalize() !in known }
        .sortedBy { it.path }
        .toList()
}

private fun locateScene(stored: String, projectDir: File): File {
    val direct = File(stored)
    if (direct.isAbsolute && direct.exists()) return direct
    File(projectDir, stored).takeIf { it.exists() }?.let { return it }
    return File(ProjectLayout.scenesDir(projectDir), stored.substringAfterLast('\\').substringAfterLast('/'))
}

fun measurePackIndex(bin: File, serializer: Serializer, runs: Int = 20): PackIndexStats {
    if (!bin.isFile) throw OpFailure("No pack at ${bin.path}")
    return FileChannelPackSource(bin).use { source ->
        PackIndexStats.measure(source, bin.length(), runs) { text ->
            serializer.decode<Atlas?>(text)?.values?.sumOf { it.size } ?: throw OpFailure("${bin.name} has no readable index")
        }
    }
}
