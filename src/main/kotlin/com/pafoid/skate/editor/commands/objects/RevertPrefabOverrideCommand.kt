package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.prefab.PrefabAsset
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import kotlinx.serialization.json.JsonElement

/**
 * Sets one overridden property of a prefab instance back to the prefab's value (ECS-28).
 *
 * The instance's live changes are captured as its overrides first, so the rebuild ([PrefabService.update]) keeps
 * every other change, including ones made in the inspector since the instance was placed. Undo restores those captured
 * overrides and rebuilds again. A rebuild replaces the instance's components and children (the root keeps its identity);
 * [resolve] then loads the models and animations they reference.
 */
class RevertPrefabOverrideCommand(
    private val instance: GameObject,
    private val key: String,
    private val asset: PrefabAsset,
    private val service: PrefabService,
    private val resolve: (GameObject) -> Unit,
) : Command {
    private var before: Map<String, JsonElement> = emptyMap()

    /** True when [key] is not overridden any more (already reverted, or the prefab changed). */
    val isNoOp: Boolean get() = key !in service.liveOverrides(instance, asset)

    override fun execute() {
        before = service.captureOverrides(instance, asset).toMap()
        service.revertOverride(instance, key)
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

    override fun getDisplayName(): String = "Revert Prefab Override"
    override fun getTargetName(): String? = instance.name
}
