package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.ecs.prefab.PrefabAsset
import com.pafoid.skate.engine.ecs.prefab.PrefabLibrary
import java.io.File

internal class ProjectPrefabs(session: EditorSession) {
    private val root = session.projectFile.parentFile
    private val serializer = session.engine.serializer
    private val library = PrefabLibrary(serializer)

    fun fileOf(id: String): File? = library.fileOf(root, id)

    fun find(idOrFile: String): PrefabAsset? {
        val isFile = idOrFile.endsWith(".${PrefabStore.EXTENSION}", ignoreCase = true)
        return library.find(root, if (isFile) idIn(idOrFile) else idOrFile)
    }

    private fun idIn(path: String): String {
        val file = File(path).let { if (it.isAbsolute) it else File(root, path) }
        if (!file.isFile) throw OpFailure("File not found: $path")
        val loaded = runCatching { PrefabStore(serializer).load(file).id }
        val id = loaded.getOrNull()
        val owner = id?.let(::fileOf)
        val problem = when {
            id == null -> "is not a prefab: ${loaded.exceptionOrNull()?.message}"
            owner == null -> "is not in the project's ${ProjectLayout.ASSETS_DIR} folder"
            owner.canonicalFile == file.canonicalFile -> return id
            else -> "has the id '$id', which ${owner.relativeTo(root).invariantSeparatorsPath} has too: " +
                "instances would follow that file"
        }
        throw OpFailure("${file.name} $problem")
    }

    fun freePath(entityName: String): String {
        val base = entityName.replace(NOT_IN_FILE_NAMES, "_").trimEnd('.', ' ').ifBlank { "Prefab" }
        val folder = ProjectLayout.typeDir(root, AssetFolder.PREFABS)
        val ids = generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base $it" }
        val free = ids.first { fileOf(it) == null && !inFolder(folder, it).exists() }
        return inFolder(folder, free).path
    }

    private fun inFolder(folder: File, id: String) = File(folder, "$id.${PrefabStore.EXTENSION}")

    private companion object {
        val NOT_IN_FILE_NAMES = Regex("""[\\/:*?"<>|\p{Cntrl}]""")
    }
}
