package com.pafoid.skate.editor.ui.actions

import com.pafoid.skate.editor.operations.ClothOps
import com.pafoid.skate.editor.operations.ClothSources
import com.pafoid.skate.editor.operations.Ref
import com.pafoid.skate.engine.assets.loading.SceneAssetRefs
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.getComponent

object ClothActions {
    fun rebuild(engine: Engine, go: GameObject, slot: String? = null) {
        val worn = go.getComponent<EquipmentComponent>()?.equipped.orEmpty()
            .filterKeys { slot == null || it == slot }
            .values.map { it.itemId }
        if (worn.isEmpty()) return run(go, slot)
        val root = engine.assetsManager.paths.projectRoot
        engine.jobSystem.runIO {
            val items = ClothSources.itemsIn(root)
            val models = worn.mapNotNull { items[it]?.equip?.model?.ifBlank { null } }.toSet()
            engine.assetsManager.prefetch(SceneAssetRefs(models = models))
            engine.jobSystem.runOnMain { run(go, slot) }
        }
    }

    fun rebuildWearers(engine: Engine, itemId: String) {
        val scene = engine.sceneManager.currentScene ?: return
        wearers(scene, itemId).forEach { (wearer, slot) -> rebuild(engine, wearer, slot) }
    }

    fun wearers(root: GameObject, itemId: String): List<Pair<GameObject, String>> {
        val own = root.getComponent<EquipmentComponent>()?.equipped.orEmpty()
            .filterValues { it.itemId == itemId }.keys.map { root to it }
        return own + root.children.flatMap { wearers(it, itemId) }
    }

    private fun run(go: GameObject, slot: String?) {
        EditorViews.run(ClothOps.rebuild, ClothOps.OnEntity(Ref.live(go), slot))
    }
}
