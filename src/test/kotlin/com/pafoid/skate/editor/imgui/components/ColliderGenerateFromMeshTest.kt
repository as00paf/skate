package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.StringManager
import io.mockk.mockk
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.CompoundHullCollider3D
import com.pafoid.skate.engine.ecs.components.CustomCollider3D
import com.pafoid.skate.engine.ecs.components.MeshCollider3D
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.ModelColliders
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.cos
import kotlin.math.sin

/** PHY-33: "Generate from mesh" on the hull and mesh colliders, each one undoable edit. */
class ColliderGenerateFromMeshTest {

    private fun strings(locale: String) = StringManager(mockk(relaxed = true), "en").apply {
        loadStrings(Assets.Strings.EDITOR_STRINGS)
        if (locale != "en") setLocale(locale)
    }

    private fun part(points: List<Vector3f>, indices: List<Int> = emptyList()) = MeshPart(
        vertices = points.flatMap { listOf(it.x, it.y, it.z) }.toFloatArray(),
        indices = indices.toIntArray(),
    )

    /** A 2 m cube at x = 5 (its eight corners, its centre, and two triangles of its bottom face). */
    private val cube = part(
        listOf(-1f, 1f).flatMap { x -> listOf(-1f, 1f).flatMap { y -> listOf(-1f, 1f).map { z -> Vector3f(5f + x, y, z) } } } + Vector3f(5f, 0f, 0f),
        listOf(0, 2, 6, 0, 6, 4),
    )

    /** A ring of 6 points around y = 3 plus a point above: a second part. */
    private val cone = part(List(6) { i -> Vector3f(cos(i.toFloat()), 3f, sin(i.toFloat())) } + Vector3f(0f, 4f, 0f), listOf(0, 1, 6))

    /** A part too small for a hull. */
    private val sliver = part(listOf(Vector3f(), Vector3f(1f, 0f, 0f), Vector3f(0f, 1f, 0f)))

    private fun model(vararg parts: MeshPart) = `3dModel`(mesh = parts.toList())

    /** [collider] on an object drawing [model]. */
    private inline fun <reified C : Component> on(model: `3dModel`?, collider: C): C {
        GameObject("Obstacle").apply {
            addComponent(RenderComponent().also { it.model = model })
            addComponent(collider)
        }
        return collider
    }

    private fun run(component: Component, changes: Map<java.lang.reflect.Field, EditComponentFieldsCommand.Change>) =
        EditComponentFieldsCommand(component, changes).also { it.execute() }

    @Test
    fun customCollider_GetsOneHullAroundTheModel_AndUndoPutsTheOldHullAndOffsetBack() {
        val collider = on(model(cube, cone), CustomCollider3D(offset = Vector3f(0f, 2f, 0f)))
        val before = collider.hullPoints.map { Vector3f(it) }

        val command = run(collider, BakedColliders.generateHull(collider, BakedColliders.sourceModel(collider)!!)!!)

        assertEquals(9 + 7, collider.hullPoints.size, "every distinct vertex of both parts")
        assertTrue(Vector3f(6f, 1f, 1f) in collider.hullPoints && Vector3f(0f, 4f, 0f) in collider.hullPoints)
        assertEquals(Vector3f(), collider.offset, "the model is already in the object's frame")
        assertTrue(collider.toShape() is ColliderShape.ConvexHull)

        command.undo()
        assertEquals(before, collider.hullPoints)
        assertEquals(Vector3f(0f, 2f, 0f), collider.offset)
    }

    @Test
    fun compoundCollider_GetsOneHullPerPart_SkippingPartsTooSmall_AndUndoes() {
        val collider = on(model(cube, sliver, cone), CompoundHullCollider3D())
        val before = collider.hulls.map { hull -> hull.map { Vector3f(it) } }

        val command = run(collider, BakedColliders.generateHulls(collider, BakedColliders.sourceModel(collider)!!)!!)

        assertEquals(2, collider.hulls.size, "the cube and the cone; the 3-point sliver is no hull")
        assertEquals(9, collider.hulls[0].size)
        assertEquals(7, collider.hulls[1].size)
        command.undo()
        assertEquals(before, collider.hulls)
    }

    @Test
    fun meshCollider_StoresTheModelsTriangles_ClearsTheModelReference_AndUndoes() {
        val collider = on(model(cube, cone), MeshCollider3D(meshRef = "guid-park"))
        val command = run(collider, BakedColliders.generateMesh(collider, BakedColliders.sourceModel(collider)!!)!!)

        assertEquals(9 + 7, collider.vertices.size)
        // The cone's indices are shifted past the cube's 9 vertices
        assertEquals(listOf(0, 2, 6, 0, 6, 4, 9, 10, 15), collider.indices)
        assertNull(collider.meshRef)
        assertEquals(3, BakedColliders.inlineTriangles(collider))

        command.undo()
        assertEquals("guid-park", collider.meshRef)
        assertEquals(4, collider.vertices.size, "the default quad again")
    }

    @Test
    fun withoutAModel_OrWithTooLittleGeometry_ThereIsNothingToGenerate() {
        assertNull(BakedColliders.sourceModel(on(null, CustomCollider3D())))
        assertNull(BakedColliders.sourceModel(on(model(), CustomCollider3D())), "a model with no parts")
        assertNull(BakedColliders.sourceModel(CustomCollider3D()), "a collider on no object")

        val tiny = model(sliver)
        assertNull(BakedColliders.generateHull(on(tiny, CustomCollider3D()), tiny))
        assertNull(BakedColliders.generateHulls(on(tiny, CompoundHullCollider3D()), tiny))
        assertNull(BakedColliders.generateMesh(on(tiny, MeshCollider3D()), tiny), "no triangles")
    }

    @Test
    fun aDenseModel_IsReducedToItsMostExtremePoints() {
        // 40 x 40 points on a sphere of radius 2: 1600 points, far over the limit
        val sphere = List(40 * 40) { i ->
            val t = Math.PI * ((i / 40) + 0.5) / 40
            val p = 2 * Math.PI * (i % 40) / 40
            Vector3f((2 * sin(t) * cos(p)).toFloat(), (2 * cos(t)).toFloat(), (2 * sin(t) * sin(p)).toFloat())
        }
        val hull = ModelColliders.hullPoints(sphere)

        assertTrue(hull.size in 64..ModelColliders.MAX_HULL_POINTS, "${hull.size} points")
        assertTrue(hull.all { it in sphere }, "only model vertices")
        val min = Vector3f(Float.MAX_VALUE); val max = Vector3f(-Float.MAX_VALUE)
        hull.forEach { min.min(it); max.max(it) }
        assertTrue(min.x < -1.9f && max.x > 1.9f && min.y < -1.9f && max.y > 1.9f && min.z < -1.9f && max.z > 1.9f, "still spans the sphere: $min..$max")
    }

    @Test
    fun theButtonsAndHints_AreTranslated() {
        val keys = listOf(
            "component.Collider3D.generate.noModel", "component.Collider3D.generate.empty",
            "component.CustomCollider3D.generate", "component.CustomCollider3D.generate.tooltip",
            "component.CompoundHullCollider3D.generate", "component.CompoundHullCollider3D.generate.tooltip",
            "component.MeshCollider3D.generate", "component.MeshCollider3D.generate.tooltip",
        )
        val en = strings("en")
        val fr = strings("fr")
        for (key in keys) {
            assertTrue(en.hasString(key) && fr.hasString(key), "$key in EN and FR")
            assertTrue(en.getString(key) != fr.getString(key), "$key is translated")
        }
        assertEquals("Générer depuis le maillage", fr.getString("component.CustomCollider3D.generate"))
    }

    /** The model `docs/testing/PHY-33.md` uses: the engine sphere on `[Physics] Ball` (382 vertices, radius 0.7). */
    @Test
    fun theShowcaseBallsSphere_GivesAHullOfAtMost128PointsOnItsSurface() {
        val vertices = java.io.File("assets/Models/sphere.obj").readLines().filter { it.startsWith("v ") }
            .map { line -> line.split(" ").filter { it.isNotBlank() }.let { Vector3f(it[1].toFloat(), it[2].toFloat(), it[3].toFloat()) } }
        assertEquals(382, vertices.size)
        val collider = on(model(part(vertices)), CustomCollider3D())
        run(collider, BakedColliders.generateHull(collider, BakedColliders.sourceModel(collider)!!)!!)
        assertTrue(collider.hullPoints.size in 100..128, "${collider.hullPoints.size} points")
        assertTrue(collider.hullPoints.all { kotlin.math.abs(it.length() - 0.7f) < 0.02f }, "every point on the sphere")
    }
}
