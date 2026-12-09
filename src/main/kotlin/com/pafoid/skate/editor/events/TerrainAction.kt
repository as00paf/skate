package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.terrain.TerrainStamp

/** Terrain inspector and context-menu edits (EDT-92), turned into undoable commands by TerrainActionHandler. */
sealed class TerrainAction(eventName: String) : Event(eventName) {
    data class ApplyPreset(val terrain: TerrainComponent, val preset: TerrainPreset) : TerrainAction("terrain.apply_preset")
    data class SetStamps(val terrain: TerrainComponent, val stamps: List<TerrainStamp>) : TerrainAction("terrain.set_stamps")
    data class CreateAsset(val terrain: TerrainComponent) : TerrainAction("terrain.create_asset")
    /** Adds a FLATTEN stamp under [target]'s bounds to the terrain beneath it. */
    data class FlattenUnder(val target: GameObject) : TerrainAction("terrain.flatten_under")
    /** Rerolls [terrain], which has edits, after the warning (EDT-95): keeping them, or discarding them first. */
    data class Reroll(val terrain: TerrainComponent, val discardEdits: Boolean) : TerrainAction("terrain.reroll")
    /** Saves [terrain]'s asset now, which unpins its edited chunks (EDT-95 memory note). */
    data class SaveAsset(val terrain: TerrainComponent) : TerrainAction("terrain.save_asset")
    /** Clears the trails pressed into [terrain] (EDT-150). */
    data class ClearTrails(val terrain: TerrainComponent) : TerrainAction("terrain.clear_trails")
}
