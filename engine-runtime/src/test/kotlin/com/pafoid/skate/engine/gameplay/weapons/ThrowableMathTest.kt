package com.pafoid.skate.engine.gameplay.weapons

import com.pafoid.skate.engine.ecs.components.AreaEffectComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ThrowableMathTest {
    private val up = Vector3f(0f, 1f, 0f)

    private fun flash(point: Vector3f) = Flash.strength(Vector3f(), Vector3f(0f, 0f, 1f), point, 10f)

    @Test
    fun Flash_FadesWithDistanceAndAngle_AndIsNothingBehind() {
        assertEquals(1f, flash(Vector3f(0f, 0f, 4f)))
        assertEquals(0.5f, flash(Vector3f(0f, 0f, 7.5f)), 1e-4f)
        assertEquals(0f, flash(Vector3f(0f, 0f, 10f)))
        assertTrue(flash(Vector3f(3f, 0f, 1f)) in 0.05f..0.95f, "at the edge of the view")
        assertEquals(0f, flash(Vector3f(3f, 0f, 0f)))
        assertEquals(0f, flash(Vector3f(0f, 0f, -1f)))
    }

    @Test
    fun Bounce_KeepsAShareOfTheSpeed_ThenRollsAndStops() {
        val velocity = Vector3f(4f, -10f, 0f)
        ProjectileMotion.bounce(velocity, up, 0.5f, 0.01f)
        assertEquals(5f, velocity.y, 1e-4f)
        assertEquals(3f, velocity.x, 1e-4f)

        val leaving = Vector3f(0f, 2f, 0f)
        ProjectileMotion.bounce(leaving, up, 0.5f, 0.01f)
        assertEquals(Vector3f(0f, 2f, 0f), leaving)

        val rolling = Vector3f(4f, -0.1f, 0f)
        repeat(300) {
            rolling.y = -0.1f
            ProjectileMotion.bounce(rolling, up, 0.5f, 0.01f)
        }
        assertTrue(rolling.length() < 0.01f, "$rolling")
    }

    @Test
    fun Lift_TurnsTheThrowUp() {
        val lifted = ProjectileMotion.lifted(Vector3f(0f, 0f, 1f), 30f)
        assertEquals(0.5f, lifted.y, 1e-4f)
        assertEquals(1f, lifted.length(), 1e-4f)
        assertEquals(up, ProjectileMotion.lifted(up, 30f))
    }

    @Test
    fun Smoke_HidesAcrossIt_NotBesideIt_NorAtArmsLengthInside_NorOnceOver() {
        val smoke = AreaEffectComponent(radius = 3f, seconds = 5f, blocksSight = true)
        val centre = Vector3f()
        fun hides(fromX: Float, toX: Float, z: Float = 0f) =
            smoke.hides(centre, Vector3f(fromX, 0f, z), Vector3f(toX, 0f, z))
        assertTrue(hides(-10f, 10f))
        assertTrue(hides(-10f, 0f), "someone inside")
        assertFalse(hides(-10f, 10f, z = 3.1f))
        assertFalse(hides(0f, 1f))
        assertFalse(hides(-10f, -5f), "in front of it")
        smoke.age = 5f
        assertFalse(hides(-10f, 10f))
    }

    private fun problemsOf(projectile: ProjectileDefinition) =
        WeaponSet(listOf(WeaponDefinition("x", kind = WeaponKind.PROJECTILE, projectile = projectile))).validate()

    @Test
    fun WeaponSet_RefusesAThrowableThatNeverGoesOff_AndKeepsTheNewFieldsWhenSaved() {
        assertEquals(1, problemsOf(ProjectileDefinition(contact = ProjectileContact.BOUNCE)).size)
        assertEquals(1, problemsOf(ProjectileDefinition(contact = ProjectileContact.STICK)).size)
        assertEquals(1, problemsOf(ProjectileDefinition(area = AreaDefinition(radius = -1f))).size)
        val projectile = ProjectileDefinition(
            contact = ProjectileContact.STICK, remote = true, liftDeg = 4f, flash = FlashDefinition(3f, 2f),
            area = AreaDefinition(radius = 2f, blocksSight = true, prefab = "Assets/Prefabs/Gas.prefab"),
        )
        assertEquals(emptyList<String>(), problemsOf(projectile))
        val set = WeaponSet(
            listOf(
                WeaponDefinition(
                    "c4", weaponClass = WeaponClass.THROWN, kind = WeaponKind.PROJECTILE, projectile = projectile,
                ),
            ),
        )
        assertEquals(set, WeaponSet.decode(set.encode()))
    }
}
