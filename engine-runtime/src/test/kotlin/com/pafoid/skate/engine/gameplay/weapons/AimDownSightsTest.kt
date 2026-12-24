package com.pafoid.skate.engine.gameplay.weapons

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AimDownSightsTest {
    private val sights = AimDownSights()
    private val rifle = AimDefinition(zoom = 2f, seconds = 0.5f, spreadScale = 0.2f, moveScale = 0.4f)

    private fun hold(aim: AimDefinition, held: Boolean, seconds: Float) =
        repeat((seconds * 100).toInt()) { sights.update(aim, held, 0.01f) }

    @Test
    fun Aim_RisesInItsTime_AndLowersInTheSame() {
        hold(rifle, held = true, seconds = 0.25f)
        assertEquals(1.5f, sights.zoom, 1e-3f)
        assertEquals(0.7f, sights.moveScale, 1e-3f)
        hold(rifle, held = true, seconds = 0.26f)
        assertEquals(1f, sights.raised)
        hold(rifle, held = false, seconds = 0.51f)
        assertEquals(1f, sights.zoom)
        assertEquals(1f, sights.moveScale)
    }

    @Test
    fun Aim_SwappedWeapon_IsLoweredWithItsOwnZoom_BeforeTheNextComesUp() {
        val pistol = AimDefinition(zoom = 1.2f, seconds = 0f)
        hold(rifle, held = true, seconds = 0.6f)
        sights.update(pistol, held = true, dt = 0.01f)
        assertEquals(1.98f, sights.zoom, 1e-3f, "no jump")
        hold(pistol, held = true, seconds = 0.6f)
        assertEquals(1.2f, sights.zoom, 1e-3f)
    }

    @Test
    fun Kick_LastsOneFrame() {
        sights.shot(1.5f)
        assertEquals(1.5f, sights.kick)
        sights.update(rifle, held = false, dt = 0.01f)
        assertEquals(0f, sights.kick)
    }

    @Test
    fun Spread_TightensAsTheWeaponComesUp() {
        val gun = WeaponDefinition("g", spreadDeg = 5f, aim = rifle)
        assertEquals(5f, gun.spreadAt(0f))
        assertEquals(1f, gun.spreadAt(1f), 1e-5f)
        assertTrue(gun.spreadAt(0.5f) in 1f..5f)
    }

    @Test
    fun WeaponSet_KeepsTheAim_AndRefusesAZoomOfZero() {
        val set = WeaponSet(listOf(WeaponDefinition("g", aim = rifle)))
        assertEquals(set, WeaponSet.decode(set.encode()))
        assertEquals(1, WeaponSet(listOf(WeaponDefinition("g", aim = rifle.copy(zoom = 0f)))).validate().size)
    }
}
