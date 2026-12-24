package com.pafoid.skate.editor.project

import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.ProjectLayout
import java.io.File

object ProjectImages {
    fun inProject(projectDir: File, path: String): String {
        if (path.isBlank() || EngineDefaults.isReference(path)) return path
        val source = File(path).let { if (it.isAbsolute) it else File(projectDir, path) }
        if (!source.isFile) return path
        val root = projectDir.canonicalFile
        if (source.canonicalFile.startsWith(root)) return source.absolutePath
        val dir = ProjectLayout.typeDir(projectDir, AssetFolder.TEXTURES).also { it.mkdirs() }
        val bytes = source.readBytes()
        var target = File(dir, source.name)
        var n = 2
        while (target.exists() && !target.readBytes().contentEquals(bytes)) {
            target = File(dir, "${source.nameWithoutExtension}_${n++}.${source.extension}")
        }
        if (!target.exists()) target.writeBytes(bytes)
        return target.absolutePath
    }
}
