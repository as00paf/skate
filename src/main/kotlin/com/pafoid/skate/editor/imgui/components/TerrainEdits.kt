package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.TerrainOps
import com.pafoid.skate.editor.operations.TerrainOps.Target
import com.pafoid.skate.editor.terrain.TerrainEditing
import com.pafoid.skate.editor.terrain.TerrainFootprint
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.terrain.TerrainStamp

object TerrainEdits {
    fun applyPreset(terrain: TerrainComponent, preset: TerrainPreset): OpResult? =
        EditorViews.run(TerrainOps.applyPreset, TerrainOps.Preset(Target(terrain = terrain), preset))

    fun setStamps(terrain: TerrainComponent, stamps: List<TerrainStamp>): OpResult? =
        TerrainEditing.active?.setStamps(terrain, stamps)

    fun createAsset(terrain: TerrainComponent): Boolean = TerrainEditing.active?.ensureAsset(terrain) ?: false

    fun reroll(terrain: TerrainComponent, discardEdits: Boolean): OpResult? =
        EditorViews.run(TerrainOps.reroll,
            TerrainOps.Reroll(Target(terrain = terrain), discardEdits, TerrainEditing.active))

    fun saveAsset(terrain: TerrainComponent) {
        TerrainEditing.active?.save(terrain)
    }

    fun clearTrails(terrain: TerrainComponent): OpResult? =
        EditorViews.run(TerrainOps.clearTrails, Target(terrain = terrain))

    fun flattenUnder(scene: Scene, target: GameObject) {
        val session = EditorViews.session ?: return
        val editing = TerrainEditing.active ?: return
        if (TerrainFootprint.flattenUnder(scene, target, editing)) {
            session.engine.logger.logEditor("Flattened terrain under ${target.name}")
        }
    }
}
