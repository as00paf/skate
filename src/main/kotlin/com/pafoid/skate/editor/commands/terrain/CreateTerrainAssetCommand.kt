package com.pafoid.skate.editor.commands.terrain

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.operations.OpKind
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import java.io.File

class CreateTerrainAssetCommand(
    private val terrain: TerrainComponent,
    private val create: (TerrainComponent) -> File?,
) : Command {
    var folder: File? = null
        private set

    override fun execute() {
        if (terrain.asset.isNotBlank()) return
        folder = runCatching { create(terrain) }.getOrNull()
    }

    override fun undo() {}
    override fun wasSuccessful(): Boolean = folder != null
    override val opKind: OpKind get() = OpKind.FILE
    override fun getTargetName(): String? = terrain.gameObject?.name
}
