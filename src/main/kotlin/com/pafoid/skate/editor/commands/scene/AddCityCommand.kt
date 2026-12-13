package com.pafoid.skate.editor.commands.scene

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.GameObjectManager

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
