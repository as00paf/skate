package com.pafoid.skate.editor.terrain

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.lighting.ModelBounds
import org.joml.Vector3f
import kotlin.math.abs

object TerrainFootprint {
    fun flattenUnder(scene: Scene, target: GameObject, editing: TerrainEditing): Boolean {
        val position = target.getComponent<Transform>()?.worldMatrix?.getTranslation(Vector3f()) ?: return false
        val terrain = terrainUnder(TerrainEditing.terrainsIn(scene), position) ?: return false
        val origin = terrain.gameObject?.getComponent<Transform>()?.worldMatrix?.getTranslation(Vector3f()) ?: Vector3f()
        val stamp = TerrainStampHandles.flattenUnder(boundsOf(target, position), origin) ?: return false
        editing.setStamps(terrain, terrain.stamps + stamp)
        return true
    }

    fun terrainUnder(terrains: List<TerrainComponent>, world: Vector3f): TerrainComponent? = terrains.firstOrNull { t ->
        val origin = t.gameObject?.getComponent<Transform>()?.worldMatrix?.getTranslation(Vector3f()) ?: Vector3f()
        val half = (t.runtime.layout?.size ?: t.effectiveSize()) * 0.5f
        abs(world.x - origin.x) <= half && abs(world.z - origin.z) <= half
    } ?: terrains.firstOrNull()

    fun hasFootprint(target: GameObject): Boolean =
        target.getComponent<RenderComponent>()?.model != null || target.children.any(::hasFootprint)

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
