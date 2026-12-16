package com.pafoid.skate.editor.assets

import com.pafoid.skate.editor.events.FileSystemEvent
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.render.shader.ShaderTemplates
import java.io.File

object ProjectShaders {
    /** Caches the option list while one Shader combo is open (scanning `Assets/` once per opening, not every frame). */
    class OptionsCache(private val scan: (File?, String?) -> List<String> = ::options) {
        private var openKey: Any? = null
        private var cached: List<String> = emptyList()

        fun frame(key: Any, open: Boolean, projectRoot: File?, current: String?): List<String> {
            if (!open) {
                if (openKey === key) { openKey = null; cached = emptyList() }
                return emptyList()
            }
            if (openKey !== key) {
                openKey = key
                cached = scan(projectRoot, current)
            }
            return cached
        }
    }

    const val EXTENSION = "glsl"
    const val NEW_SHADER_NAME = "NewShader"

    val ENGINE_MATERIAL_SHADERS: List<String> = listOf(EngineDefaults.Shaders.DEFAULT_3D, EngineDefaults.Shaders.TEXTURE_3D)

    private val basicCopies: Set<String> = EngineDefaults.Shaders.BASIC
        .mapNotNull { EngineDefaults.logicalPath(it) }
        .map { ProjectLayout.assetPath(it).lowercase() }
        .toSet()

    fun projectShaders(projectRoot: File?): List<String> {
        val assets = projectRoot?.let(ProjectLayout::assetsDir)?.takeIf { it.isDirectory } ?: return emptyList()
        return assets.walkTopDown()
            .onEnter { it == assets || !it.name.startsWith(".") }
            .filter { it.isFile && it.extension.equals(EXTENSION, ignoreCase = true) }
            .map { reference(projectRoot, it) }
            .filter { it.lowercase() !in basicCopies }
            .sorted()
            .toList()
    }

    /**
     * The Shader field's choices: the engine material shaders, then the project's shaders, plus [current] when it is
     * set and not among them (so an unusual reference still shows as selected).
     */
    fun options(projectRoot: File?, current: String?): List<String> {
        val list = ENGINE_MATERIAL_SHADERS + projectShaders(projectRoot)
        return if (current != null && current !in list) list + current else list
    }

    fun label(reference: String, engineTag: String): String {
        val name = reference.substringAfterLast('/').substringAfterLast(':')
        return if (EngineDefaults.isReference(reference)) "$name ($engineTag)" else name
    }

    fun newShaderFile(projectRoot: File): File {
        val dir = ProjectLayout.typeDir(projectRoot, AssetFolder.SHADERS)
        var n = 0
        while (true) {
            val file = File(dir, "$NEW_SHADER_NAME${if (n == 0) "" else n.toString()}.$EXTENSION")
            if (!file.exists()) return file
            n++
        }
    }

    /**
     * New Shader: asks for the template at [newShaderFile] (an undoable create), then reveals the file in the Project
     * window so the user sees where it went.
     */
    fun requestNewShader(projectRoot: File, events: EventSystem): File? {
        val file = newShaderFile(projectRoot)
        events.publish(ProjectEvent.CreateFileRequested(file.absolutePath, false, ShaderTemplates.PBR_MATERIAL))
        if (!file.isFile) return null
        events.publish(FileSystemEvent.RevealInProject(file.absolutePath))
        return file
    }

    private fun reference(projectRoot: File, file: File): String =
        file.relativeTo(projectRoot).invariantSeparatorsPath
}
