package com.pafoid.skate.engine.assets.project

import org.lwjgl.assimp.Assimp.aiImportFile
import org.lwjgl.assimp.Assimp.aiProcess_GenSmoothNormals
import org.lwjgl.assimp.Assimp.aiProcess_JoinIdenticalVertices
import org.lwjgl.assimp.Assimp.aiProcess_Triangulate
import org.lwjgl.assimp.Assimp.aiReleaseImport
import java.io.File

object FileTypes {
    fun resolve(file: File): FileType {
        if (file.isDirectory) return FileType.FOLDER
        val ext = file.extension.lowercase()
        // FBX files can hold models, animations, or both.
        if (ext == "fbx") return FbxClassifier.classify(file)
        return when {
            ext in FileType.PROJECT_FILE.extensions -> FileType.PROJECT_FILE
            ext in FileType.SCENE.extensions -> FileType.SCENE
            ext in FileType.SCRIPT_KOTLIN.extensions -> FileType.SCRIPT_KOTLIN
            ext in FileType.SCRIPT_JAVA.extensions -> FileType.SCRIPT_JAVA
            ext in FileType.TEXTURE.extensions -> FileType.TEXTURE
            ext in FileType.MODEL_3D.extensions -> FileType.MODEL_3D
            ext in FileType.ANIMATION.extensions -> FileType.ANIMATION
            ext in FileType.SOUND.extensions -> FileType.SOUND
            ext in FileType.PREFAB.extensions -> FileType.PREFAB
            ext in FileType.JSON.extensions -> FileType.JSON
            ext in FileType.CONFIG.extensions -> FileType.CONFIG
            ext in FileType.SHADER.extensions -> FileType.SHADER
            ext in FileType.MATERIAL.extensions -> FileType.MATERIAL
            ext in FileType.TEXT.extensions -> FileType.TEXT
            ext in FileType.FONT.extensions -> FileType.FONT
            ext in FileType.FRACTURE.extensions -> FileType.FRACTURE
            else -> FileType.UNKNOWN
        }
    }
}

/** Imports with Assimp to look for meshes; falls back to a raw byte scan when Assimp cannot import. */
object FbxClassifier {

    enum class Classification {
        MODEL,
        ANIMATION,
    }

    /** A file with meshes is [MODEL], with or without clips. */
    fun classify(file: File): FileType =
        when (classifyContent(file)) {
            Classification.MODEL -> FileType.MODEL_3D
            Classification.ANIMATION -> FileType.ANIMATION
        }

    fun classifyContent(file: File): Classification =
        try {
            val hasMeshes = tryImport(file) ?: scanBinary(file)
            if (hasMeshes) Classification.MODEL else Classification.ANIMATION
        } catch (_: Exception) {
            // The engine's bundled FBX files are all animation-only.
            Classification.ANIMATION
        }

    private fun tryImport(file: File): Boolean? {
        val scene = aiImportFile(
            file.path,
            aiProcess_GenSmoothNormals or aiProcess_JoinIdenticalVertices or aiProcess_Triangulate,
        ) ?: return null
        try {
            return scene.mNumMeshes() > 0
        } finally {
            aiReleaseImport(scene)
        }
    }

    private fun scanBinary(file: File): Boolean {
        val marker = "Geometry".toByteArray()
        val bytes = file.readBytes()
        for (i in 0 until bytes.size - marker.size + 1) {
            var matched = true
            for (j in marker.indices) {
                if (bytes[i + j] != marker[j]) { matched = false; break }
            }
            if (matched) return true
        }
        return false
    }
}
