package com.pafoid.skate.editor.commands.terrain

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.terrain.surface.TrailStateService

/**
 * Clears every trail pressed into a terrain (EDT-150, REN-44 §8). Trails are runtime state, not scene data, so undo
 * restores them from a snapshot taken when the command is made (the save section format, [TrailStateService]).
 */
class ClearTrailsCommand(private val terrain: TerrainComponent) : Command {
    private val trails = terrain.runtime.trails
    private val saved: ByteArray? = if (trails.tileCount == 0) null else TrailStateService.snapshot("", 0L, trails)

    /** Nothing to clear. */
    val isNoOp: Boolean get() = saved == null

    override fun execute() {
        trails.clear()
    }

    override fun undo() {
        saved?.let { TrailStateService.restore(it, trails) }
    }

    override fun getDisplayName(): String = "Clear Trails"
    override fun getTargetName(): String? = terrain.gameObject?.name
}
