package com.pafoid.skate.templates

import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.project.Project
import java.io.File

/** Every asset reference is written relative to the project folder, so the project can be moved or exported. */
class ProjectFiles(private val serializer: Serializer, projectDir: File) {
    val projectDir: File = projectDir.absoluteFile.normalize()

    fun <T> inProject(block: () -> T): T {
        val paths = serializer.assetPaths
        val previous = paths.projectRoot
        paths.projectRoot = projectDir
        try {
            return block()
        } finally {
            paths.projectRoot = previous
        }
    }

    fun writeScene(scenesDir: File, name: String, scene: Scene): File =
        File(scenesDir.absoluteFile, "$name.scene").also { file ->
            inProject { file.writeText(serializer.encodeFile(FileKind.SCENE, scene)) }
        }

    fun writeProject(project: Project): File = File(project.projectPath).also { file ->
        inProject { file.writeText(serializer.encodeFile(FileKind.PROJECT, project)) }
    }
}
