package com.pafoid.skate.engine.gameplay.weapons

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WeaponStateTest {
    private val press = Trigger(pressed = true, held = true)
    private val hold = Trigger(pressed = false, held = true)
    private val none = Trigger()

    private fun weapon(
        mode: FireMode = FireMode.SEMI,
        rpm: Float = 600f,
        magazine: Int = 3,
        reload: ReloadMode = ReloadMode.MAGAZINE,
        draw: Float = 0f,
    ) = WeaponDefinition(
        "gun", fireMode = mode, roundsPerMinute = rpm, magazineSize = magazine, reloadMode = reload,
        reloadSeconds = 1f, drawSeconds = draw, burstCount = 3,
    )

    @Test
    fun Weapon_SemiFiresOncePerPressAndWaitsOutTheInterval() {
        val state = WeaponState(weapon())
        assertEquals(1, state.tick(0.016f, press, false, 10).shots)
        assertEquals(0, state.tick(0.016f, press, false, 10).shots, "cooling down")
        repeat(10) { state.tick(0.016f, none, false, 10) }
        assertEquals(1, state.tick(0.016f, press, false, 10).shots)
        assertEquals(1, state.magazine)
    }

    @Test
    fun Weapon_AutoKeepsItsRateWhileHeld() {
        val state = WeaponState(weapon(FireMode.AUTO, rpm = 600f, magazine = 1000))
        var shots = 0
        repeat(100) { shots += state.tick(0.01f, hold, false, 10).shots }
        assertEquals(10, shots, "1 s at 600 rpm")
    }

    @Test
    fun Weapon_BurstFinishesAfterTheTriggerIsReleased() {
        val state = WeaponState(weapon(FireMode.BURST, rpm = 600f, magazine = 30))
        var shots = state.tick(0.01f, press, false, 10).shots
        repeat(100) { shots += state.tick(0.01f, none, false, 10).shots }
        assertEquals(3, shots)
    }

    @Test
    fun Weapon_EmptyAutoReloadsFromTheReserveAndTakesOnlyWhatIsThere() {
        val state = WeaponState(weapon(magazine = 3), magazine = 0)
        assertTrue(state.tick(0.016f, press, false, 2).reloadStarted)
        assertEquals(WeaponPhase.RELOADING, state.phase)
        assertEquals(0, state.tick(0.5f, press, false, 2).shots, "no firing during a magazine reload")
        val done = state.tick(0.6f, none, false, 2)
        assertTrue(done.reloadFinished)
        assertEquals(2, done.loaded)
        assertEquals(2, state.magazine)
    }

    @Test
    fun Weapon_DryFiresWithNoAmmoAndDoesNotReloadWithAnEmptyReserve() {
        val state = WeaponState(weapon(), magazine = 0)
        val tick = state.tick(0.016f, press, false, 0)
        assertTrue(tick.dryFire)
        assertFalse(tick.reloadStarted)
        assertFalse(state.tick(0.016f, hold, false, 0).dryFire, "only on the press")
    }

    @Test
    fun Weapon_ManualReloadIgnoredWhenFullOrWithoutReserve() {
        val full = WeaponState(weapon())
        assertTrue(full.tick(0.016f, none, true, 10).idle)
        val dry = WeaponState(weapon(), magazine = 1)
        assertTrue(dry.tick(0.016f, none, true, 0).idle)
        assertTrue(dry.tick(0.016f, none, true, 5).reloadStarted)
    }

    @Test
    fun Weapon_PerRoundReloadLoadsOneRoundAtATimeAndFiringInterruptsIt() {
        val state = WeaponState(weapon(reload = ReloadMode.PER_ROUND, magazine = 3), magazine = 1)
        assertTrue(state.tick(0.016f, none, true, 5).reloadStarted)
        val first = state.tick(1f, none, false, 5)
        assertEquals(1, first.loaded)
        assertFalse(first.reloadFinished)
        assertEquals(2, state.magazine)
        val interrupted = state.tick(0.016f, press, false, 4)
        assertTrue(interrupted.reloadFinished)
        assertEquals(0, interrupted.loaded)
        assertEquals(WeaponPhase.READY, state.phase)
        assertEquals(1, state.tick(0.016f, press, false, 4).shots)
    }

    @Test
    fun Weapon_SwitchingDropsAReloadAndTheNewWeaponNeedsItsDrawTime() {
        val state = WeaponState(weapon(draw = 0.3f), magazine = 0)
        state.tick(0.016f, press, false, 5)
        state.cancel()
        assertEquals(WeaponPhase.READY, state.phase)
        state.equip()
        assertEquals(0, state.tick(0.1f, press, false, 0).shots, "still being drawn")
        assertEquals(WeaponPhase.SWITCHING, state.phase)
        val ready = WeaponState(weapon(draw = 0.3f))
        ready.equip()
        ready.tick(0.2f, none, false, 0)
        assertEquals(1, ready.tick(0.2f, press, false, 0).shots)
    }

    @Test
    fun WeaponDefinition_FalloffIsLinearBetweenStartAndEnd() {
        val gun = WeaponDefinition("g", damage = 40f, falloffStart = 10f, falloffEnd = 30f, falloffMinScale = 0.5f)
        assertEquals(40f, gun.damageAt(5f))
        assertEquals(30f, gun.damageAt(20f), 1e-4f)
        assertEquals(20f, gun.damageAt(99f), 1e-4f)
        assertEquals(40f, WeaponDefinition("g", damage = 40f).damageAt(500f), "no falloff by default")
    }

    @Test
    fun WeaponSet_ValidatesAndRoundTrips() {
        val good = WeaponSet(listOf(WeaponDefinition("rifle", ammoType = "ammo.rifle", fireMode = FireMode.AUTO)))
        assertEquals(emptyList<String>(), good.validate { it == "ammo.rifle" })
        assertEquals(good, WeaponSet.decode(good.encode()))
        val bad = WeaponSet(
            listOf(
                WeaponDefinition("a", roundsPerMinute = 0f),
                WeaponDefinition("a", ammoType = "missing", magazineSize = 0),
                WeaponDefinition(""),
            ),
        )
        val problems = bad.validate { false }
        assertTrue(problems.any { "twice" in it })
        assertTrue(problems.any { "roundsPerMinute" in it })
        assertTrue(problems.any { "magazineSize" in it })
        assertTrue(problems.any { "missing" in it })
        assertTrue(problems.any { "blank" in it })
    }
}
