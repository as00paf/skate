package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.prefab.PrefabAsset
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import kotlinx.serialization.json.JsonElement

/**
 * Sets overridden properties of a prefab instance back to the prefab's values (ECS-28: one row's Revert; ECS-23:
 * Revert all, as one undo step).
 *
 * The instance's live changes are captured as its overrides first, so the rebuild ([PrefabService.update]) keeps
 * every other change, including ones made in the inspector since the instance was placed. Undo restores those captured
 * overrides and rebuilds again. A rebuild replaces the instance's components and children (the root keeps its identity);
 * [resolve] then loads the models and animations they reference.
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

    /** True when none of [keys] is overridden any more (already reverted, or the prefab changed). */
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
