package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.events.TerrainAction
import com.pafoid.skate.editor.imgui.EditorToast
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.TerrainOps
import com.pafoid.skate.editor.operations.TerrainOps.Target
import com.pafoid.skate.editor.operations.runInEditor
import com.pafoid.skate.editor.terrain.TerrainEditing
import com.pafoid.skate.editor.terrain.TerrainStampHandles
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.SceneAction
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.lighting.ModelBounds
import org.joml.Vector3f
import java.io.File
import kotlin.math.abs

/**
 * Terrain editing: runs inspector and context-menu requests as the terrain operations ([TerrainOps]) on the editor's
 * [session], owns the [TerrainEditing] service the brush tool uses, and saves terrain assets when their scene is saved.
 */
class TerrainActionHandler(
    eventSystem: EventSystem,
    private val session: EditorSession,
    private val sceneManager: SceneManager,
    private val strings: StringManager,
    private val logger: LoggerService,
) {
    val editing = TerrainEditing(
        dataDir = { session.projects.currentProject?.getProjectDirectory()?.absoluteFile?.let { File(it, "Assets/Data") } },
        register = { folder -> session.projects.assetRegistry()?.register(folder) },
        session = { session },
        created = { _, folder -> EditorToast.show(strings.getString("component.TerrainComponent.asset.created", folder.name)) },
        onError = { logger.logEditor(it, LoggerService.LogLevel.ERROR) },
    )

    init {
        TerrainEditing.active = editing
        eventSystem.subscribe<TerrainAction.ApplyPreset> { e ->
            TerrainOps.applyPreset.runInEditor(session, TerrainOps.Preset(Target(terrain = e.terrain), e.preset))
        }
        eventSystem.subscribe<TerrainAction.SetStamps> { e -> editing.setStamps(e.terrain, e.stamps) }
        eventSystem.subscribe<TerrainAction.CreateAsset> { e ->
            val result = TerrainOps.createAsset.runInEditor(session, TerrainOps.WithEditing(Target(terrain = e.terrain), editing))
            TerrainOps.createdFolder(result)?.let { EditorToast.show(strings.getString("component.TerrainComponent.asset.created", it.name)) }
        }
        eventSystem.subscribe<TerrainAction.FlattenUnder> { e -> flattenUnder(e.target) }
        eventSystem.subscribe<TerrainAction.Reroll> { e ->
            TerrainOps.reroll.runInEditor(session, TerrainOps.Reroll(Target(terrain = e.terrain), e.discardEdits, editing))
        }
        eventSystem.subscribe<TerrainAction.SaveAsset> { e -> editing.save(e.terrain) }
        eventSystem.subscribe<TerrainAction.ClearTrails> { e -> TerrainOps.clearTrails.runInEditor(session, Target(terrain = e.terrain)) }
        eventSystem.subscribe<SceneAction.Saved> { e -> TerrainEditing.terrainsIn(e.scene).forEach(editing::save) }
    }

    private fun flattenUnder(target: GameObject) {
        val scene = sceneManager.currentScene ?: return
        val position = target.getComponent<Transform>()?.worldMatrix?.getTranslation(Vector3f()) ?: return
        val terrain = terrainUnder(TerrainEditing.terrainsIn(scene), position) ?: return
        val origin = terrain.gameObject?.getComponent<Transform>()?.worldMatrix?.getTranslation(Vector3f()) ?: Vector3f()
        val stamp = TerrainStampHandles.flattenUnder(boundsOf(target, position), origin) ?: return
        editing.setStamps(terrain, terrain.stamps + stamp)
        logger.logEditor("Flattened terrain under ${target.name}")
    }

    companion object {
        fun terrainUnder(terrains: List<TerrainComponent>, world: Vector3f): TerrainComponent? = terrains.firstOrNull { t ->
            val origin = t.gameObject?.getComponent<Transform>()?.worldMatrix?.getTranslation(Vector3f()) ?: Vector3f()
            val half = (t.runtime.layout?.size ?: t.effectiveSize()) * 0.5f
            abs(world.x - origin.x) <= half && abs(world.z - origin.z) <= half
        } ?: terrains.firstOrNull()

        fun hasFootprint(target: GameObject): Boolean =
            target.getComponent<RenderComponent>()?.model != null || target.children.any(::hasFootprint)

        /** World bounding spheres of the meshes in [target]'s tree; a 0.5 m sphere at [position] when it has none. */
        fun boundsOf(target: GameObject, position: Vector3f): List<Pair<Vector3f, Float>> {
            val out = ArrayList<Pair<Vector3f, Float>>()
            fun walk(go: GameObject) {
                val model = go.getComponent<RenderComponent>()?.model
                val transform = go.getComponent<Transform>()
                if (model != null && transform != null) {
                    val c = Vector3f()
                    val r = ModelBounds.of(model).toWorld(transform.worldMatrix, c)
                    out += c to r
                }
                go.children.forEach(::walk)
            }
            walk(target)
            return out.ifEmpty { listOf(Vector3f(position) to 0.5f) }
        }
    }
}
