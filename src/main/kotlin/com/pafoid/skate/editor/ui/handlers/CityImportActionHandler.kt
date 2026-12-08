package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.assetimport.osm.CityResult
import com.pafoid.skate.editor.commands.scene.AddCityCommand
import com.pafoid.skate.editor.events.CityImportAction
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import java.io.File

/**
 * City from OpenStreetMap (EDT-71): registers a generated city's files with the project's asset registry and adds an
 * instance of its prefab to the open scene as one undoable [AddCityCommand]. Main thread (the instance's models load
 * through [resolve]).
 */
class CityImportActionHandler(
    eventSystem: EventSystem,
    private val undoRedoManager: UndoRedoManager,
    private val serializer: Serializer,
    private val gameObjectManager: GameObjectManager,
    private val scene: () -> Scene?,
    private val register: (File) -> Unit,
    private val resolve: (GameObject) -> Unit,
) {
    init {
        eventSystem.subscribe<CityImportAction.AddToScene> { e -> add(e.result) }
    }

    fun add(result: CityResult): GameObject? {
        result.files.forEach { runCatching { register(it) } }
        val target = scene() ?: return null
        val city = PrefabService(serializer).instantiate(result.prefab)
        resolve(city)
        undoRedoManager.executeCommand(AddCityCommand(city, target, gameObjectManager))
        return city
    }
}
