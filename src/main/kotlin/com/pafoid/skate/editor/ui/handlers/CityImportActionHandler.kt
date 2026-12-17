package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.assetimport.osm.CityGenerator
import com.pafoid.skate.editor.assetimport.osm.CityResult
import com.pafoid.skate.editor.events.CityImportAction
import com.pafoid.skate.editor.operations.AssetOps
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.runInEditor
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import java.io.File

/**
 * City from OpenStreetMap: registers a generated city's files with the project's asset registry and adds an instance of
 * its prefab to the open scene, through the add city operation.
 */
class CityImportActionHandler(
    eventSystem: EventSystem,
    private val session: EditorSession,
    private val serializer: Serializer,
    private val gameObjectManager: GameObjectManager,
    private val scene: () -> Scene?,
    private val register: (File) -> Unit,
    private val resolve: (GameObject) -> Unit,
    private val generator: () -> CityGenerator? = { null },
    private val backend: () -> PhysicsBackend = { PhysicsBackend.BULLET },
    private val io: (() -> Unit) -> Unit = { it() },
    private val main: (() -> Unit) -> Unit = { it() },
    /** The outcome of a regeneration: a message key and its arguments; true for an error. */
    private val report: (String, List<Any>, Boolean) -> Unit = { _, _, _ -> },
) {
    init {
        eventSystem.subscribe<CityImportAction.AddToScene> { e -> add(e.result) }
        eventSystem.subscribe<CityImportAction.Regenerate> { e -> regenerate(e.snapshot) }
    }

    fun regenerate(snapshot: File): Boolean {
        val gen = generator() ?: return false.also { report("city.msg.no_project", emptyList(), true) }
        val physics = backend()
        io {
            val outcome = runCatching { gen.regenerate(snapshot, null, physics) }
            main {
                outcome.onSuccess { result ->
                    result.files.forEach { runCatching { register(it) } }
                    report("city.msg.regenerated", listOf(result.prefab.id), false)
                }.onFailure { e -> report("city.msg.generate_failed", listOf(e.message ?: e.javaClass.simpleName), true) }
            }
        }
        return true
    }

    fun add(result: CityResult): GameObject? {
        val target = scene()
        if (target == null) {
            result.files.forEach { runCatching { register(it) } }
            return null
        }
        val args = AssetOps.AddCity(target.name, null, result, target, register, resolve, gameObjectManager, serializer)
        if (AssetOps.addCity.runInEditor(session, args) !is OpResult.Ok) return null
        return target.selectedGameObject // the add selects the new city
    }
}
