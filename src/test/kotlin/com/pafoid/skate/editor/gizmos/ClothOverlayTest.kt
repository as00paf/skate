package com.pafoid.skate.editor.gizmos

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ClothComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.APPEARANCE_PREFIX
import com.pafoid.skate.engine.ecs.systems.ClothSystem
import com.pafoid.skate.engine.physics3d.cloth.ClothProfile
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ClothOverlayTest {
    private class Line(val from: Vector3f, val to: Vector3f, val color: Vector3f)

    private val lines = mutableListOf<Line>()
    private val overlay = ClothOverlay { a, b, color -> lines += Line(Vector3f(a), Vector3f(b), color) }
    private val view = EditorVisuals.viewBasis(Vector3f())
    private val scene = Scene("s")
    private val cloths = ClothSystem()

    private fun cloth(name: String, parent: GameObject, profile: ClothProfile): GameObject {
        val go = GameObject(name).addComponent(Transform()).addComponent(ClothComponent(profile, 1f, 1f))
        parent.addChild(go)
        return go
    }

    private fun count(color: Vector3f) = lines.count { it.color == color }

    @Test
    fun ClothOverlay_DrawsParticlesThreadsTheCutAndReachableCircles() {
        val profile = ClothProfile(rows = 3, columns = 3, maxDistanceTop = 0.1f, maxDistanceBottom = 0.5f)
        val banner = cloth("Banner", scene, profile)
        cloths.init(scene)
        cloths.update(1f / 60f)
        overlay.draw(emptyList(), cloths::solverOf, view)
        assertTrue(lines.isEmpty(), "nothing selected")

        overlay.draw(listOf(banner), cloths::solverOf, view)
        assertEquals(3 * 4 + 2, count(ClothOverlay.PINNED_COLOR), "three marks and the line along the cut")
        assertEquals(6 * 4, count(ClothOverlay.FREE_COLOR))
        assertEquals(6 + 6 + 4, count(ClothOverlay.THREAD_COLOR), "rows, columns and one diagonal per cell")
        assertEquals(3 * 16, count(ClothOverlay.REACH_COLOR), "only distances short against the cloth")
        assertEquals(0, count(ClothOverlay.BODY_COLOR))
    }

    @Test
    fun ClothOverlay_OfAWearer_DrawsItsGarmentsAndTheirCapsules() {
        val hero = GameObject("Hero").addComponent(Transform())
        scene.addChild(hero)
        val garment = cloth(APPEARANCE_PREFIX + "TORSO", hero, ClothProfile(rows = 2, columns = 2))
        val held = cloth("Held flag", hero, ClothProfile())
        cloths.init(scene)
        cloths.update(1f / 60f)
        assertEquals(1, ClothOverlay.clothsOf(hero).size, "a child of its own is selected by itself")
        assertEquals(1, ClothOverlay.clothsOf(held).size)

        val solver = checkNotNull(cloths.solverOf(ClothOverlay.clothsOf(garment).single())) { "not simulated" }
        solver.capsules.resize(1)
        solver.capsules.set(0, Vector3f(0f, 1f, 0f), Vector3f(0f, 2f, 0f), 0.25f)
        overlay.draw(listOf(hero), cloths::solverOf, view)
        val body = lines.filter { it.color == ClothOverlay.BODY_COLOR }.flatMap { listOf(it.from, it.to) }
        assertEquals(0.75f, body.minOf { it.y }, 1e-3f)
        assertEquals(2.25f, body.maxOf { it.y }, 1e-3f)
        assertEquals(0.25f, body.maxOf { it.x }, 1e-3f)
    }
}
