package com.pafoid.skate.editor.terrain

import com.pafoid.skate.engine.assets.terrain.TerrainAssets
import com.pafoid.skate.engine.assets.terrain.TerrainDocument
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.getComponent

/**
 * Writes the terrain inspector's edits (layers, biomes and their layer and scatter rules, climate, recipe and the other
 * settings) into each terrain's asset when its scene is saved, with the chunks whose own save failed ([TerrainPins]).
 */
class TerrainSettingsSave(
    private val stored: (String) -> TerrainDocument? = TerrainAssets::document,
    private val save: (TerrainComponent) -> Unit = { if (TerrainAssets.save(it) != null) TerrainPins.unpin(it.runtime) },
) {
    fun saveChanged(root: GameObject): List<TerrainComponent> =
        terrainsIn(root).filter { changed(it) }.onEach(save)

    fun changed(terrain: TerrainComponent): Boolean {
        val ref = terrain.asset.takeIf { it.isNotBlank() } ?: return false
        return terrain.runtime.pinned.isNotEmpty() || TerrainDocument.of(terrain) != stored(ref)
    }

    companion object {
        fun terrainsIn(root: GameObject): List<TerrainComponent> {
            val out = ArrayList<TerrainComponent>()
            fun visit(o: GameObject) {
                o.getComponent<TerrainComponent>()?.let { out.add(it) }
                o.children.forEach(::visit)
            }
            visit(root)
            return out
        }
    }
}
