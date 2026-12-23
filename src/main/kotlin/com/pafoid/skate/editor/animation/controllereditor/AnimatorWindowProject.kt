package com.pafoid.skate.editor.animation.controllereditor

import com.pafoid.skate.engine.assets.project.AssetPaths
import java.io.File

class AnimatorWindowProject(
    private val scan: () -> List<ProjectClip> = { emptyList() },
    private val dir: () -> File? = { null },
) {
    val root: File? get() = dir()
    val animationsDir: File? get() = root?.let { File(it, "Assets${File.separator}Animations") }

    fun clips(): List<ProjectClip> = scan()

    fun reference(path: String): String = AssetPaths.projectReference(path, root)

    fun paths(references: List<String>): List<String> {
        val folder = root ?: return references
        return references.map { AssetPaths.resolveProjectReference(it, folder) }
    }
}
