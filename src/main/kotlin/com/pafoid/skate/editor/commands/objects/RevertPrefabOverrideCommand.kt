package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.prefab.PrefabAsset
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import kotlinx.serialization.json.JsonElement

/**
 * Sets overridden properties of a prefab instance back to the prefab's values (one row's Revert; Revert all, as one
 * undo step).
 */
class RevertPrefabOverrideCommand(
    private val instance: GameObject,
    private val keys: Collection<String>,
    private val asset: PrefabAsset,
    private val service: PrefabService,
    private val resolve: (GameObject) -> Unit,
) : Command {
    constructor(instance: GameObject, key: String, asset: PrefabAsset, service: PrefabService, resolve: (GameObject) -> Unit) :
        this(instance, listOf(key), asset, service, resolve)

    private var before: Map<String, JsonElement> = emptyMap()

    val isNoOp: Boolean get() = service.liveOverrides(instance, asset).keys.none { it in keys }

    override fun execute() {
        before = service.captureOverrides(instance, asset).toMap()
        keys.forEach { service.revertOverride(instance, it) }
        rebuild()
    }

    override fun undo() {
        service.restoreOverrides(instance, before)
        rebuild()
    }

    private fun rebuild() {
        service.update(instance, asset)
        resolve(instance)
    }

    override fun getDisplayName(): String = if (keys.size == 1) "Revert Prefab Override" else "Revert Prefab Overrides"
    override fun getTargetName(): String? = instance.name
}
