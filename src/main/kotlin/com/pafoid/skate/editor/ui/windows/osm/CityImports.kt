package com.pafoid.skate.editor.ui.windows.osm

import com.pafoid.skate.editor.assetimport.osm.CityGenerator
import com.pafoid.skate.editor.assetimport.osm.CityResult
import com.pafoid.skate.editor.operations.AssetOps
import com.pafoid.skate.editor.operations.EditorService
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.systems.BackgroundJobs
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import java.io.File

class CityImports(
    private val session: EditorSession,
    private val register: (File) -> Unit,
    private val generator: () -> CityGenerator? = { null },
    private val backend: () -> PhysicsBackend = { PhysicsBackend.BULLET },
    private val jobs: BackgroundJobs = BackgroundJobs.immediate,
    private val report: (String, List<Any>, Boolean) -> Unit = { _, _, _ -> },
) : EditorService {
    private val engine get() = session.engine

    override fun start() {
        active = this
    }

    override fun close() {
        if (active === this) active = null
    }

    fun regenerate(snapshot: File): Boolean {
        val gen = generator() ?: return false.also { report("city.msg.no_project", emptyList(), true) }
        val physics = backend()
        jobs.io {
            val outcome = runCatching { gen.regenerate(snapshot, null, physics) }
            jobs.main {
                outcome.onSuccess { result ->
                    result.files.forEach { runCatching { register(it) } }
                    report("city.msg.regenerated", listOf(result.prefab.id), false)
                }.onFailure { e ->
                    report("city.msg.generate_failed", listOf(e.message ?: e.javaClass.simpleName), true)
                }
            }
        }
        return true
    }

    fun add(result: CityResult): GameObject? {
        val target = engine.sceneManager.currentScene?.takeIf { it.prefabSource == null }
        val resolve: (GameObject) -> Unit = engine.sceneManager::resolveReferences
        val args = target?.let {
            AssetOps.AddCity(it.name, null, result, it, register, resolve, engine.gameObjectManager, engine.serializer)
        }
        if (args == null) result.files.forEach { runCatching { register(it) } }
        val added = args?.let { session.run(AssetOps.addCity, it) } is OpResult.Ok
        return target?.selectedGameObject?.takeIf { added }
    }

    companion object {
        @Volatile
        var active: CityImports? = null
    }
}
