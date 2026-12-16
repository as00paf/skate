package com.pafoid.skate.editor.commands.terrain

import com.pafoid.skate.editor.commands.SetValueCommand
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.terrain.TerrainStamp

class SetTerrainStampsCommand(terrain: TerrainComponent, after: List<TerrainStamp>) : SetValueCommand<List<TerrainStamp>>(
    terrain.stamps.toList(), after.toList(), { terrain.gameObject?.name },
    { stamps -> terrain.stamps.clear(); terrain.stamps.addAll(stamps) },
)
