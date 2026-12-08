package com.pafoid.skate.editor.terrain

import com.pafoid.skate.engine.assets.terrain.TerrainAssets
import com.pafoid.skate.engine.assets.terrain.TerrainDocument
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.getComponent

/**
 * EDT-96: writes the terrain inspector's edits (layers, biomes and their layer and scatter rules, climate, recipe and
 * the other settings) into each terrain's asset when its scene is saved.
 *
 * A linked asset's `terrain.json` is applied over the component whenever a terrain is built fresh (scene reopen,
 * `TerrainAssets.beforeBuild`), so settings edited in the inspector and only saved in the scene would come back as
 * the asset's older values. Sculpt strokes already save the asset; this covers every other edit. Only terrains whose
 * settings differ from the stored document are saved, since a save also compares every chunk with its generated
 * heights.
 */
class TerrainSettingsSave(
    private val stored: (String) -> TerrainDocument? = TerrainAssets::document,
    private val save: (TerrainComponent) -> Unit = { if (TerrainAssets.save(it) != null) TerrainPins.unpin(it.runtime) },
) {
    /** Saves the asset of every terrain under [root] whose settings changed; returns the terrains saved. */
    fun saveChanged(root: GameObject): List<TerrainComponent> =
        terrainsIn(root).filter { changed(it) }.onEach(save)

    /** True when [terrain] has an asset whose stored document differs from the terrain's current settings. */
    fun changed(terrain: TerrainComponent): Boolean {
        val ref = terrain.asset.takeIf { it.isNotBlank() } ?: return false
        return TerrainDocument.of(terrain) != stored(ref)
    }

    companion object {
        /** Every terrain on [root] and its descendants. */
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
