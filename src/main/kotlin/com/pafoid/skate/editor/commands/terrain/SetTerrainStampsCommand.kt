package com.pafoid.skate.editor.commands.terrain

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.terrain.TerrainStamp

class SetTerrainStampsCommand(
    private val terrain: TerrainComponent,
    after: List<TerrainStamp>,
) : Command {
    private val before: List<TerrainStamp> = terrain.stamps.toList()
    private val after: List<TerrainStamp> = after.toList()

    val isNoOp: Boolean get() = before == after

    override fun execute() = set(after)
    override fun undo() = set(before)

    private fun set(stamps: List<TerrainStamp>) {
        terrain.stamps.clear()
        terrain.stamps.addAll(stamps)
    }

    override fun getDisplayName(): String = "Edit Terrain Stamps"
    override fun getTargetName(): String? = terrain.gameObject?.name
}
