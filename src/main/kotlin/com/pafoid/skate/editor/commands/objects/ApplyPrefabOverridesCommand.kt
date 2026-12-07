package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.ReportsFailure
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.prefab.PrefabAsset
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.ecs.prefab.saveChanged
import kotlinx.serialization.json.JsonElement

/**
 * Writes the overridden properties [keys] of [instance] into its prefab (ECS-23, Apply).
 *
 * Every open instance of the prefab first captures its live changes against [asset] (the prefab as it is now). The
 * new prefab is saved to its `.prefab`, then each instance is rebuilt from it with its own overrides; [instance]
 * drops [keys], which the prefab now holds. Undo writes [asset] back and rebuilds every instance with the overrides
 * it had; if the file cannot be written, undo changes nothing and fails like Apply (ECS-35). Rebuilt instances get new components, so older undo entries about them do nothing (ECS-23 Q3, ECS-34).
 */
class ApplyPrefabOverridesCommand(
    private val instance: GameObject,
    private val keys: Collection<String>,
    private val asset: PrefabAsset,
    private val service: PrefabService,
    private val store: PrefabStore,
    private val sceneManager: SceneManager,
) : Command, ReportsFailure {
    override val errorTitleKey = "error.prefab_apply.title"
    private var failure: String? = null
    private var undoFailure: String? = null
    private var captured: Map<GameObject, Map<String, JsonElement>> = emptyMap()

    /** True when none of [keys] is overridden any more. */
    val isNoOp: Boolean get() = service.liveOverrides(instance, asset).keys.none { it in keys }

    override fun execute() {
        undoFailure = null
        val file = sceneManager.prefabFileOf(asset.id)
        if (file == null) {
            // The dialog's message (error.prefab_apply.message) explains; the detail line names what failed.
            failure = asset.id
            return
        }
        val applied = service.applyOverrides(asset, instance, keys)
        val instances = (sceneManager.prefabInstancesOf(asset.id) + instance).distinct()
        captured = instances.associateWith { service.captureOverrides(it, asset).toMap() }
        try {
            store.saveChanged(applied, file)
        } catch (e: Exception) {
            failure = "${file.absolutePath}: ${e.message}"
            return
        }
        failure = null
        captured.forEach { (go, overrides) ->
            service.restoreOverrides(go, if (go === instance) overrides - keys.toSet() else overrides)
            sceneManager.rebuildPrefabInstance(go, applied)
        }
    }

    override fun undo() {
        val file = sceneManager.prefabFileOf(asset.id)
        if (file == null) {
            undoFailure = "Prefab '${asset.id}' has no file in this project."
            return
        }
        // ECS-35: a read-only or locked file must not throw out of undo; nothing changes and the error is reported.
        try {
            store.saveChanged(asset, file)
        } catch (e: Exception) {
            undoFailure = "${file.absolutePath}: ${e.message ?: e.javaClass.simpleName}"
            return
        }
        undoFailure = null
        captured.forEach { (go, overrides) ->
            service.restoreOverrides(go, overrides)
            sceneManager.rebuildPrefabInstance(go, asset)
        }
    }

    override fun wasSuccessful(): Boolean = failure == null
    override fun getFailureReason(): String? = failure
    override fun undoFailure(): String? = undoFailure
    override fun getDisplayName(): String = "Apply to Prefab"
    override fun getTargetName(): String? = instance.name
}
