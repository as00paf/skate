package com.pafoid.skate.editor.project

import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.loading.SceneAssetRefs
import com.pafoid.skate.engine.assets.meta.AssetId
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.core.Engine
import java.io.File

class OpenSceneFiles(private val engine: Engine) {
    private val assets get() = engine.assetsManager
    private val root: File? get() = assets.paths.projectRoot?.absoluteFile?.normalize()

    fun flushSaves() = engine.sceneManager.flushSaves()

    fun moved(from: File, to: File) {
        val source = from.absoluteFile.normalize()
        val target = to.absoluteFile.normalize()
        val follow = { path: String ->
            follow(path) { file ->
                when {
                    file == source -> target
                    file.startsWith(source) -> File(target, file.relativeTo(source).path)
                    else -> null
                }
            }
        }
        assets.filesMoved(follow)
        rewriteOpenScenes(
            AssetPathRewriter(
                follow,
                onModel = { model, path -> model.also { it.path = path } },
                onTexture = { texture, path -> texture.also { it.filePath = path } },
            ),
        )
    }

    fun prefetch(files: Map<File, File>) {
        val loaded = inProject(files).filterKeys { assets.getModel(it.path) != null || assets.hasTexture(it.path) }
        val (models, textures) = loaded.entries.partition { (old, _) -> assets.getModel(old.path) != null }
        val refs = SceneAssetRefs(
            textures = textures.mapTo(HashSet()) { it.value.path },
            models = models.mapTo(HashSet()) { it.value.path },
        )
        if (!refs.isEmpty()) assets.prefetch(refs)
    }

    fun replaced(files: Map<File, File>) {
        val moves = inProject(files).filter { (old, new) -> new.isFile && !old.exists() }
        if (moves.isEmpty()) return
        assets.paths.filesMoved()
        rewriteOpenScenes(
            AssetPathRewriter(
                { path -> follow(path, moves::get) },
                onModel = { _, path -> assets.loadModel(path) },
                onTexture = { texture, path -> reloaded(texture, path) },
            ),
        )
    }

    private fun reloaded(texture: Texture, path: String): Texture {
        val loaded = assets.getTexture(path)
        return if (loaded.flip == texture.flip) loaded else loaded.copy(flip = texture.flip).also { it.adopt(loaded) }
    }

    private fun rewriteOpenScenes(rewriter: AssetPathRewriter) =
        engine.sceneManager.openScenes.toList().forEach(rewriter::rewrite)

    private fun inProject(files: Map<File, File>): Map<File, File> {
        val dir = root ?: return emptyMap()
        val canonical = dir.canonicalFile
        fun spelledAsProject(file: File) =
            if (file.startsWith(dir)) file.normalize() else File(dir, file.canonicalFile.relativeTo(canonical).path)
        return files.entries.associate { (old, new) -> spelledAsProject(old) to spelledAsProject(new) }
    }

    private fun follow(path: String, target: (File) -> File?): String? {
        val dir = root?.takeUnless { path.isBlank() || EngineDefaults.isReference(path) || isId(path) } ?: return null
        val absolute = AssetPaths.isAbsolute(path)
        val file = if (absolute) File(path) else File(dir, path)
        val next = target(file.absoluteFile.normalize())?.path
        return if (absolute) next else next?.let { AssetPaths.relativize(it, dir) }
    }

    private fun isId(path: String) = AssetId.parseOrNull(path) != null
}
