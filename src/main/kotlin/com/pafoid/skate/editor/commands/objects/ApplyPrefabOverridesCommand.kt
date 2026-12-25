package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.KeepsChangedFiles
import com.pafoid.skate.editor.commands.ReportsFailure
import com.pafoid.skate.editor.commands.project.FileEdits
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.prefab.PrefabAsset
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.ecs.prefab.saveChanged
import kotlinx.serialization.json.JsonElement
import java.io.File

class ApplyPrefabOverridesCommand(
    private val instance: GameObject,
    private val keys: Collection<String>,
    private val asset: PrefabAsset,
    private val service: PrefabService,
    private val store: PrefabStore,
    private val sceneManager: SceneManager,
) : Command, ReportsFailure, KeepsChangedFiles {
    override val errorTitleKey = "error.prefab_apply.title"
    private var failure: String? = null
    private var undoFailure: String? = null
    private var edits: FileEdits? = null
    private var captured: Map<GameObject, Map<String, JsonElement>> = emptyMap()

    val isNoOp: Boolean get() = service.liveOverrides(instance, asset).keys.none { it in keys }

    override val keptFiles: List<File> get() = edits?.keptFiles.orEmpty()

    override fun execute() {
        if (edits?.isStillKept == true) return
        undoFailure = null
        failure = sceneManager.prefabFileOf(asset.id).let { if (it == null) asset.id else applyTo(it) }
    }

    private fun applyTo(file: File): String? {
        val applied = service.applyOverrides(asset, instance, keys)
        val instances = (sceneManager.prefabInstancesOf(asset.id) + instance).distinct()
        captured = instances.associateWith { service.captureOverrides(it, asset).toMap() }
        val made = FileEdits.before(file)
        try {
            store.saveChanged(applied, file)
            made.written()
            edits = made
        } catch (e: Exception) {
            return "${file.absolutePath}: ${e.message}"
        }
        captured.forEach { (go, overrides) ->
            service.restoreOverrides(go, if (go === instance) overrides - keys.toSet() else overrides)
            sceneManager.rebuildPrefabInstance(go, applied, asset)
        }
        return null
    }

    override fun undo() {
        val file = sceneManager.prefabFileOf(asset.id)
        undoFailure = when {
            file == null -> "Prefab '${asset.id}' has no file in this project."
            edits?.mayUndo() == false -> null
            else -> putBack(file)
        }
    }

    private fun putBack(file: File): String? {
        try {
            store.saveChanged(asset, file)
        } catch (e: Exception) {
            return "${file.absolutePath}: ${e.message ?: e.javaClass.simpleName}"
        }
        captured.forEach { (go, overrides) ->
            service.restoreOverrides(go, overrides)
            sceneManager.rebuildPrefabInstance(go, asset)
        }
        return null
    }

    override fun wasSuccessful(): Boolean = failure == null
    override fun getFailureReason(): String? = failure
    override fun undoFailure(): String? = undoFailure
    override fun getDisplayName(): String = "Apply to Prefab"
    override fun getTargetName(): String? = instance.name
}
