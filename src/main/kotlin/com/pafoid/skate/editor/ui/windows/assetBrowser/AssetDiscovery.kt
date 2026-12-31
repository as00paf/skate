package com.pafoid.skate.editor.ui.windows.assetBrowser

import com.pafoid.skate.editor.systems.AssetFolders
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.ProjectLayout
import java.io.File

object AssetDiscovery {
    const val PROJECT_ASSETS_DIR = ProjectLayout.ASSETS_DIR
    const val ENGINE_ASSETS_DIR = "assets"

    private val COMPANIONS = setOf("mtl", "bin")

    private val CLIP_HOLDERS = setOf("glb", "gltf", "fbx")

    fun root(projectRoot: File?, engineRoot: File = File(System.getProperty("user.dir"))): File =
        projectRoot?.let { File(it, PROJECT_ASSETS_DIR) } ?: File(engineRoot, ENGINE_ASSETS_DIR)

    fun folderOf(file: File): AssetFolder? {
        val ext = file.extension.lowercase()
        if (ext in COMPANIONS) return null
        if (ext == "glb" && '@' in file.nameWithoutExtension) return AssetFolder.ANIMATIONS
        return AssetFolders.folderFor(file)
    }

    fun discover(root: File, folderOf: (File) -> AssetFolder? = ::folderOf): Map<AssetFolder, List<File>> {
        if (!root.isDirectory) return emptyMap()
        return root.walkTopDown()
            .onEnter { it == root || !it.name.startsWith(".") }
            .filter { it.isFile }
            .mapNotNull { file ->
                val folder = if (holdsClips(root, file)) AssetFolder.ANIMATIONS else folderOf(file)
                folder?.let { it to file }
            }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, files) -> files.sortedWith(byName) }
    }

    fun discover(root: File, folder: AssetFolder): List<File> = discover(root)[folder].orEmpty()

    private fun holdsClips(root: File, file: File): Boolean =
        file.extension.lowercase() in CLIP_HOLDERS && file.startsWith(File(root, AssetFolder.ANIMATIONS.dirName))

    fun isModelTexture(root: File, file: File): Boolean {
        val parts = runCatching { file.relativeTo(root).invariantSeparatorsPath }.getOrNull()?.split('/') ?: return false
        return parts.size >= 3 && parts.first() == AssetFolder.MODELS.dirName
    }

    val byName: Comparator<File> = compareBy({ it.name.lowercase() }, { it.path })
}
