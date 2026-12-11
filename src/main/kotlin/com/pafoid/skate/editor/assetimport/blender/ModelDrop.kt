package com.pafoid.skate.editor.assetimport.blender

import com.pafoid.skate.engine.assets.project.FileType
import java.io.File

object ModelDrop {
    fun modelFor(path: String): String? {
        val file = File(path)
        return when {
            BlenderOutputs.isBlend(file) -> BlenderOutputs.mainFile(file)?.path
            file.extension.lowercase() in FileType.MODEL_3D.extensions -> path
            else -> null
        }
    }
}
