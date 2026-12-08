package com.pafoid.skate.editor.commands.scene

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.GameObjectManager

/**
 * Adds a generated city's prefab instance to [scene] and selects it (AST-17 §3, EDT-71). Undo takes it out of the
 * scene; the generated files stay in the project (they are assets, like an import), so redo adds it back.
 */
class AddCityCommand(
    private val city: GameObject,
    private val scene: Scene,
    private val gameObjectManager: GameObjectManager,
) : Command {
    override fun execute() {
        gameObjectManager.addGameObject(city, scene)
        scene.selectedGameObject = city
        scene.isDirty = true
    }

    override fun undo() {
        gameObjectManager.removeGameObject(city)
        scene.removeFromSelection(city)
        scene.isDirty = true
    }

    override fun getDisplayName(): String = "Add City"
    override fun getTargetName(): String = city.name
}
