package com.pafoid.skate.editor.commands.terrain

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.KeepsSceneData
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.terrain.surface.TrailStateService

class ClearTrailsCommand(private val terrain: TerrainComponent) : Command, KeepsSceneData {
    private val trails = terrain.runtime.trails
    private val saved: ByteArray? = if (trails.tileCount == 0) null else TrailStateService.snapshot("", 0L, trails)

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
