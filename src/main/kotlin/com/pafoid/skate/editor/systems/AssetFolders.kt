package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.animation.AnimatorControllerCatalog
import com.pafoid.skate.engine.assets.ai.AiProfile
import com.pafoid.skate.engine.assets.navigation.NavFormat
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.FileType
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.surface.SurfaceAsset
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import java.io.File

object AssetFolders {
    private val MODEL_COMPANIONS = setOf("mtl", "bin")

    private val DATA_EXTENSIONS = setOf(AiProfile.EXTENSION, NavFormat.EXTENSION, SurfaceAsset.EXTENSION)

    fun folderFor(file: File): AssetFolder? {
        val name = file.name.lowercase()
        if (file.name == ProjectLayout.STRINGS_FILE) return null
        if (AnimatorControllerCatalog.isController(name)) return AssetFolder.ANIMATIONS
        if (name.endsWith(ITEM_SUFFIX)) return AssetFolder.ITEMS
        if (file.extension.equals("blend", ignoreCase = true)) return AssetFolder.MODELS
        if (file.extension.lowercase() in MODEL_COMPANIONS) return AssetFolder.MODELS
        if (file.extension.lowercase() in DATA_EXTENSIONS) return AssetFolder.DATA
        if (file.extension.lowercase() in ScriptLanguage.ALL_EXTENSIONS) return AssetFolder.SCRIPTS
        return when (FileTypeResolver.resolve(file)) {
            FileType.MODEL_3D, FileType.FRACTURE -> AssetFolder.MODELS
            FileType.ANIMATION -> AssetFolder.ANIMATIONS
            FileType.TEXTURE -> AssetFolder.TEXTURES
            FileType.MATERIAL -> AssetFolder.MATERIALS
            FileType.SOUND -> AssetFolder.SOUNDS
            FileType.SCRIPT_KOTLIN, FileType.SCRIPT_JAVA -> AssetFolder.SCRIPTS
            FileType.SHADER -> AssetFolder.SHADERS
            FileType.FONT -> AssetFolder.FONTS
            FileType.PREFAB -> AssetFolder.PREFABS
            FileType.JSON, FileType.CONFIG, FileType.TEXT -> AssetFolder.DATA
            else -> null
        }
    }

    fun targetDir(projectDir: File, file: File): File = when {
        FileTypeResolver.resolve(file) == FileType.SCENE -> ProjectLayout.scenesDir(projectDir)
        else -> folderFor(file)?.let { ProjectLayout.typeDir(projectDir, it) } ?: ProjectLayout.assetsDir(projectDir)
    }

    const val ITEM_SUFFIX = ".item.json"
}
