package com.pafoid.skate.engine.ecs

import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.FileVersion
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.prefab.PrefabSource
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor
import java.util.concurrent.ForkJoinPool

/**
 * Exact pre-play state of a scene, stored as serialized scene data plus the selection (as child-index paths).
 * Resetting reloads the scene from it, so every object, component, physics body, script and animation state
 * returns to what was saved, instead of relying on per-component `reset()` hooks (which restore factory defaults).
 */
class ScenePlaySnapshot private constructor(
    written: () -> String,
    private val selectionPaths: List<List<Int>>,
    /** `Scene.isDirty` is not saved, so the snapshot keeps the pre-Play unsaved marker itself. */
    private val wasDirty: Boolean,
    /** The captured scene's [Scene.sourceFile], kept by its copies: a stopped or reset scene saves to its own file. */
    val sourceFile: File?,
    private val fileVersion: FileVersion?,
    private val prefabSource: PrefabSource?,
) {
    private val data by lazy(written)

    fun decode(serializer: Serializer): Scene =
        serializer.decodeFile<Scene>(FileKind.SCENE, data).also {
            it.sourceFile = sourceFile
            it.fileVersion = fileVersion
            it.prefabSource = prefabSource
        }

    /** Whether [other] holds the same scene data; the selection and the unsaved marker do not count. */
    fun hasSameData(other: ScenePlaySnapshot): Boolean = data == other.data

    fun selectionIn(scene: Scene): List<GameObject> = selectionPaths.mapNotNull { path ->
        var node: GameObject = scene
        for (i in path) node = node.persistentChildren.getOrNull(i) ?: return@mapNotNull null
        node
    }

    /**
     * Replaces [current] in [sceneManager] by a fresh copy of this snapshot, in the same tab. It stays active if
     * [current] was. The copy keeps the captured `isDirty`: edits thrown away by the restore leave no unsaved marker.
     * Objects that still exist keep their session `uId` (matched by `guid`), so per-object editor state such as the
     * hierarchy's expanded nodes survives Stop and Reset. Returns the new scene.
     */
    fun restore(sceneManager: SceneManager, serializer: Serializer, current: Scene): Scene {
        val fresh = decode(serializer)
        fresh.isDirty = wasDirty
        keepSessionIds(current, fresh)
        sceneManager.replaceScene(current, fresh)
        fresh.setSelection(selectionIn(fresh))
        return fresh
    }

    companion object {
        /** The scene is copied before this returns; its text is then written on [writer]. */
        fun capture(
            scene: Scene,
            serializer: Serializer,
            writer: Executor = ForkJoinPool.commonPool(),
        ): ScenePlaySnapshot {
            val paths = scene.selectedGameObjects.mapNotNull { pathOf(scene, it) }
            val saved = serializer.snapshot(scene)
            val text = CompletableFuture.supplyAsync({ serializer.fileText(FileKind.SCENE, saved) }, writer)
            return ScenePlaySnapshot(
                text::join, paths, scene.isDirty, scene.sourceFile, scene.fileVersion, scene.prefabSource,
            )
        }

        fun keepSessionIds(old: GameObject, fresh: GameObject) {
            val byGuid = HashMap<String, Int>()
            fun collect(go: GameObject) {
                byGuid[go.guid] = go.uId
                go.children.forEach(::collect)
            }
            fun apply(go: GameObject) {
                byGuid[go.guid]?.let { if (go.uId != it) go.uId = it }
                go.children.forEach(::apply)
            }
            collect(old)
            apply(fresh)
        }

        private fun pathOf(root: GameObject, target: GameObject): List<Int>? {
            if (root === target) return emptyList()
            root.persistentChildren.forEachIndexed { i, child -> pathOf(child, target)?.let { return listOf(i) + it } }
            return null
        }
    }
}
