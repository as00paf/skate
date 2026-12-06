package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand.Change
import com.pafoid.skate.editor.events.ComponentFieldAction
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.CompoundHullCollider3D
import com.pafoid.skate.engine.ecs.components.CustomCollider3D
import com.pafoid.skate.engine.ecs.components.MIN_HULL_POINTS
import com.pafoid.skate.engine.ecs.components.MeshCollider3D
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.CollisionMeshes
import imgui.ImGui
import org.joml.Vector3f
import java.lang.reflect.Field

/** Pure logic of the baked-geometry collider inspectors (PHY-37): counts the inspector shows and the "bake" edit. */
internal object BakedColliders {
    private fun field(name: String): Field = MeshCollider3D::class.java.getDeclaredField(name).also { it.isAccessible = true }

    /** Inline triangles of [c]: complete index triples whose indices all point at a vertex. */
    fun inlineTriangles(c: MeshCollider3D): Int =
        c.indices.chunked(3).count { tri -> tri.size == 3 && tri.all { it in c.vertices.indices } }

    fun hullCount(c: CompoundHullCollider3D): Int = c.hulls.count { it.size >= MIN_HULL_POINTS }

    fun hullPoints(c: CompoundHullCollider3D): Int = c.hulls.sumOf { it.size }

    /** True when the hull points of [c] form a usable convex hull (the shape falls back to a box otherwise). */
    fun usableHull(c: CustomCollider3D): Boolean = c.hullPoints.size >= 4

    /**
     * The edit that copies [model]'s triangles into [c]'s inline vertices and indices and clears its `meshRef`, so the
     * scene stores the geometry itself. One gesture: the inline data and the reference change together.
     */
    fun bakeChanges(c: MeshCollider3D, model: ColliderShape.TriangleMesh): Map<Field, Change> = linkedMapOf(
        field("vertices") to Change(c.vertices.map { Vector3f(it) }, model.vertices.map { Vector3f(it) }),
        field("indices") to Change(c.indices.toList(), model.indices.toList()),
        field("meshRef") to Change(c.meshRef, null),
    )
}

private fun Engine.count(key: String, id: String, labelKey: String, vararg args: Any) {
    val strings = stringManager
    inspectorRow(strings, id, labelKey) {
        wrappedHint(strings.getString(key, *args))
    }
}

/** MeshCollider3D inspector (PHY-37): offset and the model picker, the baked triangle counts read-only, and "bake". */
fun MeshCollider3D.imgui(engine: Engine) {
    val strings = engine.stringManager
    ImGui.pushID(System.identityHashCode(this))
    reflectedImgui(engine, setOf("vertices", "indices"))

    val model = meshRef?.takeIf { it.isNotBlank() }?.let { CollisionMeshes.get(it) }
    if (!meshRef.isNullOrBlank()) {
        if (model == null) wrappedHint(strings.getString("component.MeshCollider3D.model.unavailable"))
        else engine.count("component.MeshCollider3D.model.counts", "modelCounts", "component.MeshCollider3D.model",
            model.vertices.size, model.indices.size / 3)
    }
    engine.count("component.MeshCollider3D.counts", "vertices", "component.MeshCollider3D.vertices",
        vertices.size, BakedColliders.inlineTriangles(this))
    engine.count("component.MeshCollider3D.indices.counts", "indices", "component.MeshCollider3D.indices", indices.size)

    if (model != null) {
        val bake = strings.tipped(ImGui.button(strings.label("component.MeshCollider3D.bake")), "component.MeshCollider3D.bake")
        if (bake) {
            engine.eventSystem.publish(ComponentFieldAction.Edited(this, BakedColliders.bakeChanges(this, model)))
        }
    }
    ImGui.popID()
}

/** CustomCollider3D inspector (PHY-37): offset and the hull point count, read-only. */
fun CustomCollider3D.imgui(engine: Engine) {
    ImGui.pushID(System.identityHashCode(this))
    reflectedImgui(engine, setOf("hullPoints"))
    engine.count("component.CustomCollider3D.counts", "hullPoints", "component.CustomCollider3D.hullPoints", hullPoints.size)
    if (!BakedColliders.usableHull(this)) wrappedHint(engine.stringManager.getString("component.CustomCollider3D.fallback"))
    ImGui.popID()
}

/** CompoundHullCollider3D inspector (PHY-37): offset and the hull and point counts, read-only. */
fun CompoundHullCollider3D.imgui(engine: Engine) {
    ImGui.pushID(System.identityHashCode(this))
    reflectedImgui(engine, setOf("hulls"))
    engine.count("component.CompoundHullCollider3D.counts", "hulls", "component.CompoundHullCollider3D.hulls",
        BakedColliders.hullCount(this), BakedColliders.hullPoints(this))
    if (BakedColliders.hullCount(this) == 0) wrappedHint(engine.stringManager.getString("component.CompoundHullCollider3D.fallback"))
    ImGui.popID()
}
