package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand.Change
import com.pafoid.skate.editor.events.ComponentFieldAction
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ModelColliders
import com.pafoid.skate.engine.ecs.components.CompoundHullCollider3D
import com.pafoid.skate.engine.ecs.components.CustomCollider3D
import com.pafoid.skate.engine.ecs.components.MIN_HULL_POINTS
import com.pafoid.skate.engine.ecs.components.MeshCollider3D
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.CollisionMeshes
import imgui.ImGui
import org.joml.Vector3f
import java.lang.reflect.Field
import java.util.WeakHashMap

/** Pure logic of the baked-geometry collider inspectors (PHY-37): counts the inspector shows and the "bake" edit. */
internal object BakedColliders {
    private fun field(name: String): Field = field(MeshCollider3D::class.java, name)

    private fun field(type: Class<*>, name: String): Field = type.getDeclaredField(name).also { it.isAccessible = true }

    /** The model drawn by [component]'s object, when it has geometry: what "Generate from mesh" reads (PHY-33). */
    fun sourceModel(component: Component): `3dModel`? =
        component.gameObject?.getComponent<RenderComponent>()?.model?.takeIf { m -> m.mesh.any { it.vertices.size >= 3 } }

    /** The offset goes back to zero: the model's vertices are already in the object's frame. */
    private fun offsetChange(offset: Vector3f) = Change(Vector3f(offset), Vector3f())

    /** "Generate from mesh" for a hull: one convex hull around the whole model; null when it gives no usable hull. */
    fun generateHull(c: CustomCollider3D, model: `3dModel`): Map<Field, Change>? {
        val points = ModelColliders.convexHull(model).takeIf { it.size >= MIN_HULL_POINTS } ?: return null
        val type = CustomCollider3D::class.java
        return linkedMapOf(
            field(type, "hullPoints") to Change(c.hullPoints.map { Vector3f(it) }, points),
            field(type, "offset") to offsetChange(c.offset),
        )
    }

    /** "Generate from mesh" for a compound hull: one hull per model part; null when no part gives a usable hull. */
    fun generateHulls(c: CompoundHullCollider3D, model: `3dModel`): Map<Field, Change>? {
        val hulls = ModelColliders.partHulls(model).takeIf { it.isNotEmpty() } ?: return null
        val type = CompoundHullCollider3D::class.java
        return linkedMapOf(
            field(type, "hulls") to Change(c.hulls.map { hull -> hull.map { Vector3f(it) } }, hulls),
            field(type, "offset") to offsetChange(c.offset),
        )
    }

    /** "Generate from mesh" for a mesh collider: the model's triangles stored inline, no model reference; null without triangles. */
    fun generateMesh(c: MeshCollider3D, model: `3dModel`): Map<Field, Change>? {
        val mesh = ModelColliders.triangles(model) ?: return null
        return bakeChanges(c, mesh) + (field("offset") to offsetChange(c.offset))
    }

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

/**
 * The "Generate from mesh" button (PHY-33) under a collider's counts: [generate] gives the edit from the object's own
 * model, published as one undoable gesture. Without a model the button is disabled and a hint says why.
 */
private fun Engine.generateButton(component: Component, labelKey: String, generate: (`3dModel`) -> Map<Field, Change>?) {
    val strings = stringManager
    val model = BakedColliders.sourceModel(component)
    ImGui.beginDisabled(model == null)
    val clicked = strings.tipped(MImGui.fitButton(strings.label(labelKey)), labelKey)
    ImGui.endDisabled()
    if (model == null) {
        wrappedHint(strings.getString("component.Collider3D.generate.noModel"))
        return
    }
    if (clicked) {
        val changes = generate(model)
        if (changes == null) generateFailed[component] = Unit
        else {
            generateFailed.remove(component)
            eventSystem.publish(ComponentFieldAction.Edited(component, changes))
        }
    }
    if (component in generateFailed) wrappedHint(strings.getString("component.Collider3D.generate.empty"))
}

/** Colliders whose last "Generate from mesh" found no usable geometry, so the hint stays until the next try. */
private val generateFailed = WeakHashMap<Component, Unit>()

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
    engine.generateButton(this, "component.MeshCollider3D.generate") { BakedColliders.generateMesh(this, it) }
    ImGui.popID()
}

/** CustomCollider3D inspector (PHY-37): offset and the hull point count, read-only; "Generate from mesh" (PHY-33). */
fun CustomCollider3D.imgui(engine: Engine) {
    ImGui.pushID(System.identityHashCode(this))
    reflectedImgui(engine, setOf("hullPoints"))
    engine.count("component.CustomCollider3D.counts", "hullPoints", "component.CustomCollider3D.hullPoints", hullPoints.size)
    if (!BakedColliders.usableHull(this)) wrappedHint(engine.stringManager.getString("component.CustomCollider3D.fallback"))
    engine.generateButton(this, "component.CustomCollider3D.generate") { BakedColliders.generateHull(this, it) }
    ImGui.popID()
}

/** CompoundHullCollider3D inspector (PHY-37): offset and the hull and point counts, read-only; "Generate from mesh" (PHY-33). */
fun CompoundHullCollider3D.imgui(engine: Engine) {
    ImGui.pushID(System.identityHashCode(this))
    reflectedImgui(engine, setOf("hulls"))
    engine.count("component.CompoundHullCollider3D.counts", "hulls", "component.CompoundHullCollider3D.hulls",
        BakedColliders.hullCount(this), BakedColliders.hullPoints(this))
    if (BakedColliders.hullCount(this) == 0) wrappedHint(engine.stringManager.getString("component.CompoundHullCollider3D.fallback"))
    engine.generateButton(this, "component.CompoundHullCollider3D.generate") { BakedColliders.generateHulls(this, it) }
    ImGui.popID()
}
