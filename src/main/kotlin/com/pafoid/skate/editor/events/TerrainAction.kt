package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.terrain.TerrainStamp

sealed class TerrainAction(eventName: String) : Event(eventName) {
    data class ApplyPreset(val terrain: TerrainComponent, val preset: TerrainPreset) : TerrainAction("terrain.apply_preset")
    data class SetStamps(val terrain: TerrainComponent, val stamps: List<TerrainStamp>) : TerrainAction("terrain.set_stamps")
    data class CreateAsset(val terrain: TerrainComponent) : TerrainAction("terrain.create_asset")
    data class FlattenUnder(val target: GameObject) : TerrainAction("terrain.flatten_under")
    data class Reroll(val terrain: TerrainComponent, val discardEdits: Boolean) : TerrainAction("terrain.reroll")
    /** Saves [terrain]'s asset now, which unpins its edited chunks. */
    data class SaveAsset(val terrain: TerrainComponent) : TerrainAction("terrain.save_asset")
    data class ClearTrails(val terrain: TerrainComponent) : TerrainAction("terrain.clear_trails")
}
