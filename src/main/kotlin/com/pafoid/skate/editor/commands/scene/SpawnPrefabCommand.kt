package com.pafoid.skate.editor.commands.scene

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.assets.prefab.MaterialType
import com.pafoid.skate.engine.assets.prefab.PrefabType
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import org.joml.Vector3f

class SpawnPrefabCommand(
    private val prefabType: PrefabType,
    private val position: Vector3f?,
    private val material: MaterialType?,
    private val prefabsGenerator: PrefabsGenerator,
    private val gameObjectManager: GameObjectManager,
    private val scene: Scene,
) : Command {
    private var createdObject: GameObject? = null

    override fun execute() {
        val result = prefabsGenerator.spawn(prefabType, position, material)
        createdObject = result
        // Into [scene] itself: the object manager's own scene is another one in a headless session (none loaded).
        gameObjectManager.addGameObject(result, scene)
        scene.isDirty = true
    }

    override fun undo() {
        createdObject?.let { obj ->
            gameObjectManager.removeGameObject(obj)
        }
    }

    override fun getDisplayName(): String = "Spawn ${prefabType.name.lowercase().replace('_', ' ')}"
    override fun getTargetName(): String? = createdObject?.name
}
