package com.pafoid.skate.editor.commands.terrain

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.terrain.TerrainBrush
import com.pafoid.skate.editor.terrain.TerrainEditRecorder.Snapshot
import com.pafoid.skate.engine.ecs.components.TerrainComponent

class TerrainStrokeCommand(
    private val terrain: TerrainComponent,
    private val before: Map<Pair<Int, Int>, Snapshot>,
    private val after: Map<Pair<Int, Int>, Snapshot>,
    private val painted: Boolean,
    private val save: (TerrainComponent) -> Unit,
) : Command {
    override val labelKey: String = "command.TerrainStrokeCommand." + if (painted) "paint" else "sculpt"

    val chunkCount: Int get() = before.size

    override fun execute() {
        TerrainBrush.restore(terrain.runtime, after)
        save(terrain)
    }

    override fun undo() {
        TerrainBrush.restore(terrain.runtime, before)
        save(terrain)
    }

    override fun getTargetName(): String? = terrain.gameObject?.name
}
