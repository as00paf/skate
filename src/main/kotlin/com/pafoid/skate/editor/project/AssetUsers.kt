package com.pafoid.skate.editor.project

import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.utils.AssetsPacker
import java.io.File

object AssetUsers {
    fun search(session: EditorSession, target: File): (() -> List<String>)? {
        val projectDir = session.projects.getProjectDirectory() ?: return null
        val unsaved = unsavedScenes(session, projectDir)
        return { find(projectDir, target, unsaved) }
    }

    fun find(projectDir: File, target: File, unsaved: Map<File, String> = emptyMap()): List<String> {
        val root = projectDir.canonicalFile
        val removed = Removed(root, target.canonicalFile)
        if (removed.files.isEmpty()) return emptyList()
        val collector = AssetsPacker.referenceCollector(root, removed.registry)
        val texts = unsaved.mapKeys { it.key.canonicalFile }
        val saved = root.walkTopDown()
            .onEnter { it == root || holdsUsers(it, root) }
            .filter { it.isFile && !AssetMeta.isSidecar(it) }
        fun usesTarget(file: File) = runCatching {
            collector.referencesOf(file, texts[file], removed::mayBeNamedBy).any(removed.files::contains)
        }.getOrDefault(false)
        return (saved + texts.keys).distinct()
            .filter { it !in removed.files && usesTarget(it) }
            .map { it.relativeToOrSelf(root).invariantSeparatorsPath }
            .sortedWith(compareBy<String> { !it.endsWith(SCENE) }.thenBy(String.CASE_INSENSITIVE_ORDER) { it })
            .toList()
    }

    private fun holdsUsers(dir: File, root: File) =
        !dir.name.startsWith(".") && dir != ProjectLayout.buildsDir(root) && !AssetRegistry.isRootNonAssetDir(dir, root)

    private fun unsavedScenes(session: EditorSession, projectDir: File): Map<File, String> {
        val tracksEdits = session.undoRedo.sceneEdits != null
        val scenes = if (tracksEdits) session.scenes.filter { it.isDirty } else session.changedScenes
        return scenes.mapNotNull { scene ->
            runCatching { session.engine.serializer.encodeFile(FileKind.SCENE, scene) }.getOrNull()
                ?.let { fileOf(scene, projectDir) to it }
        }.toMap()
    }

    private fun fileOf(scene: Scene, projectDir: File): File =
        scene.prefabSource?.file ?: scene.saveFile(ProjectLayout.scenesDir(projectDir))

    private class Removed(root: File, target: File) {
        private val entries = target.walkTopDown().filterNot { AssetMeta.isSidecar(it) }.toList()
        val files = entries.filterTo(HashSet()) { it.isFile }
        val registry = AssetRegistry(root)
        private val names = HashSet<String>()

        init {
            val folderAssets = generateSequence(target.parentFile) { it.parentFile }.takeWhile { it.startsWith(root) }
                .filter(AssetRegistry::isFolderAsset)
            val named = entries.filter { it.isFile || AssetRegistry.isFolderAsset(it) }
            (named + folderAssets).forEach { file ->
                names += file.name.lowercase()
                if (AssetMeta.read(file) != null) names += registry.register(file).value.lowercase()
            }
        }

        fun mayBeNamedBy(token: String): Boolean =
            token.substringAfterLast('/').substringAfterLast('\\').lowercase() in names
    }

    private const val SCENE = ".scene"
}
