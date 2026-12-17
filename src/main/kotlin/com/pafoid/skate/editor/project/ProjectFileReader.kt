package com.pafoid.skate.editor.project

import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.project.Project
import kotlinx.serialization.json.JsonObject
import java.io.File

object ProjectFileReader {
    fun read(serializer: Serializer, file: File): Project {
        val element = serializer.json.parseToJsonElement(file.readText())
        val upgraded = if (element is JsonObject) serializer.migrations.upgrade(FileKind.PROJECT, element) else element
        val root = file.absoluteFile.parentFile
        val absolute = AssetPaths.rewrite(upgraded) { AssetPaths.absolute(it, root) }
        val project = serializer.json.decodeFromJsonElement(Project.serializer(), absolute)
        project.projectPath = file.absolutePath
        return project
    }

    fun readOrNull(serializer: Serializer, file: File): Project? =
        if (file.isFile) runCatching { read(serializer, file) }.getOrNull() else null
}
