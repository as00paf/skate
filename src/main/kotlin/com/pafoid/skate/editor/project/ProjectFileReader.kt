package com.pafoid.skate.editor.project

import com.pafoid.skate.editor.vcs.ConflictMarkers
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.project.Project
import kotlinx.serialization.json.JsonObject
import java.io.File

object ProjectFileReader {
    fun read(serializer: Serializer, file: File): Project = decode(serializer, file.readText(), file)

    fun decode(serializer: Serializer, text: String, file: File): Project {
        val element = serializer.json.parseToJsonElement(ConflictMarkers.requireClean(file.name, text))
        val upgraded = if (element is JsonObject) serializer.migrations.upgrade(FileKind.PROJECT, element) else element
        val root = file.absoluteFile.parentFile
        val absolute = AssetPaths.absoluteProjectJson(upgraded, root)
        val project = serializer.json.decodeFromJsonElement(Project.serializer(), absolute)
        project.projectPath = file.absolutePath
        project.defaultScene = ownScene(project.defaultScene, root)
        project.scenesPath = project.scenesPath.map { ownScene(it, root) }.distinct()
        return project
    }

    private fun ownScene(stored: String, root: File): String {
        if (!AssetPaths.isAbsolute(stored) || AssetPaths.relativize(stored, root) != stored) return stored
        val parts = File(stored).normalize().path.split('/', '\\').filter(String::isNotEmpty)
        return parts.indices.drop(1)
            .map { File(root, parts.drop(it).joinToString("/")) }
            .firstOrNull { it.isFile }?.absoluteFile?.normalize()?.path ?: stored
    }

    fun readOrNull(serializer: Serializer, file: File): Project? =
        if (file.isFile) runCatching { read(serializer, file) }.getOrNull() else null
}
