package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.HealthSystem
import com.pafoid.skate.engine.events.HitEvent
import com.pafoid.skate.engine.requireComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ScreenOverlaysTest {
    private val events = EventSystem()
    private val scene = Scene("fps")
    private val forward = Vector3f(0f, 0f, -1f)
    private val health = HealthSystem(events)
    private val overlays = ScreenOverlaySystem(events) { forward }
    private val player = character("Player", Vector3f(10f, 0f, 10f), InputSource.LOCAL)

    init {
        scene.addChild(player)
        listOf(health, overlays).forEach { it.init(scene) }
        scene.isRunning = true
    }

    private fun character(name: String, at: Vector3f, source: InputSource) = GameObject(name)
        .addComponent(Transform(at)).addComponent(PlayerController())
        .addComponent(InputStateComponent(source = source)).addComponent(HealthComponent(100f))

    private fun enemyAt(x: Float, z: Float) = GameObject("Enemy").addComponent(Transform(Vector3f(x, 0f, z)))

    private fun hit(attacker: GameObject?, amount: Float = 20f, target: GameObject = player) =
        events.publish(HitEvent(attacker, target, amount))

    private fun step(seconds: Float) = repeat((seconds * 100f + 0.5f).toInt()) { overlays.update(0.01f) }

    private fun shown(name: String) = scene.findByTag(name).any { it.requireComponent<UICanvasComponent>().shown }

    private fun opacity(overlay: String, part: String) = scene.findByTag(overlay).single()
        .children.single { it.name == part }.requireComponent<UIElementComponent>().opacity

    private fun edges() = listOf(DamageOverlay.TOP, DamageOverlay.RIGHT, DamageOverlay.BOTTOM, DamageOverlay.LEFT)
        .map { opacity(DamageOverlay.NAME, it) }

    @Test
    fun DamageFlash_ShowsOnTheHit_AndIsGoneAfterItsTime() {
        step(0.1f)
        assertTrue(scene.findByTag(DamageOverlay.NAME).isEmpty(), "nothing is added before it is needed")

        hit(enemyAt(10f, 0f))
        step(0.01f)
        assertTrue(shown(DamageOverlay.NAME))
        val early = opacity(DamageOverlay.NAME, DamageOverlay.TOP)
        step(0.3f)
        assertTrue(opacity(DamageOverlay.NAME, DamageOverlay.TOP) in 0.01f..early - 0.01f, "it fades")
        step(DamageOverlayMath.FLASH_SECONDS)
        assertFalse(shown(DamageOverlay.NAME))
        assertEquals(listOf(0f, 0f, 0f, 0f), edges())
    }

    @Test
    fun DamageFlash_ShowsTheSideOfTheAttacker_AndTurnsWithTheCamera() {
        hit(enemyAt(20f, 10f))
        step(0.01f)
        assertEquals(listOf(false, true, false, false), edges().map { it > 0.5f })
        assertEquals(3, edges().count { it == 0f })

        forward.set(1f, 0f, 0f)
        step(0.01f)
        assertTrue(edges()[0] > 0.5f, "the player turned to face it")
        assertEquals(0f, edges()[1], 1e-4f)
    }

    @Test
    fun DamageFlash_WithNoOrigin_ShowsEveryEdge_AndTwoAttackersShowBoth() {
        hit(null)
        step(0.01f)
        assertTrue(edges().all { it > 0.5f })
        step(1f)

        hit(enemyAt(10f, 20f))
        hit(enemyAt(0f, 10f))
        step(0.01f)
        assertEquals(listOf(false, false, true, true), edges().map { it > 0.5f })
        assertEquals(2, edges().count { it == 0f })
    }

    @Test
    fun Damage_ToOthers_OrOfNothing_ShowsNoOverlay() {
        val other = character("Other", Vector3f(), InputSource.AI)
        scene.addChild(other)
        hit(enemyAt(5f, 5f), 90f, other)
        hit(enemyAt(5f, 5f), 0f)
        step(0.6f)
        assertTrue(scene.findByTag(DamageOverlay.NAME).isEmpty())
    }

    @Test
    fun Vignette_ShowsWhileHealthIsLow_AndFadesOutOnceHealed() {
        hit(null, 60f)
        step(1f)
        assertFalse(shown(DamageOverlay.NAME), "40 % is not low")

        hit(null, 20f)
        step(1f)
        val low = opacity(DamageOverlay.NAME, DamageOverlay.VIGNETTE)
        assertEquals(DamageOverlayMath.vignette(0.2f), low, 1e-4f)
        hit(null, 15f)
        step(1f)
        assertTrue(opacity(DamageOverlay.NAME, DamageOverlay.VIGNETTE) > low, "stronger the lower the health")

        player.requireComponent<HealthComponent>().current = 100f
        step(1f)
        assertFalse(shown(DamageOverlay.NAME))
    }

    @Test
    fun WhiteOut_HoldsItsStrength_ThenIsGoneAfterItsTime() {
        overlays.whiteOut(0.8f, 2f)
        step(0.5f)
        assertEquals(0.8f, opacity(WhiteOutOverlay.NAME, WhiteOutOverlay.WHITE), 1e-4f)
        step(1f)
        assertTrue(opacity(WhiteOutOverlay.NAME, WhiteOutOverlay.WHITE) in 0.01f..0.79f)
        step(0.6f)
        assertFalse(shown(WhiteOutOverlay.NAME))
    }

    @Test
    fun WhiteOut_TheStrongestOfSeveralShows_AndBadValuesDoNothing() {
        overlays.whiteOut(Float.NaN, 1f)
        overlays.whiteOut(1f, 0f)
        overlays.whiteOut(1f, Float.POSITIVE_INFINITY)
        step(0.01f)
        assertTrue(scene.findByTag(WhiteOutOverlay.NAME).isEmpty())

        overlays.whiteOut(5f, 1f)
        overlays.whiteOut(0.3f, 4f)
        step(0.1f)
        assertEquals(1f, opacity(WhiteOutOverlay.NAME, WhiteOutOverlay.WHITE), "strength is at most 1")
        step(1f)
        assertEquals(0.3f, opacity(WhiteOutOverlay.NAME, WhiteOutOverlay.WHITE), 1e-4f)
    }

    @Test
    fun Overlays_CoverTheWholeScreen_TakeNoInput_AndAreNeverSaved() {
        hit(null, 90f)
        overlays.whiteOut(1f, 1f)
        step(0.01f)
        val white = scene.findByTag(WhiteOutOverlay.NAME).single()
        val damage = scene.findByTag(DamageOverlay.NAME).single()
        listOf(damage, white).forEach { overlay ->
            assertTrue(overlay.isRuntimeOnly)
            assertFalse(overlay.requireComponent<UICanvasComponent>().useSafeArea)
            assertTrue(UiTree.elements(overlay).none { it.interactable })
        }
        val hud = AmmoWidget.create().requireComponent<UICanvasComponent>().sortOrder
        assertTrue(damage.requireComponent<UICanvasComponent>().sortOrder < hud)
        assertTrue(white.requireComponent<UICanvasComponent>().sortOrder > hud)
    }

    @Test
    fun AuthoredOverlay_IsUsedInstead_AndStopClearsWhatWasRunning() {
        val own = DamageOverlay.create().apply { removeChild(children.first { it.name == DamageOverlay.VIGNETTE }) }
        scene.addChild(own)
        hit(null, 90f)
        overlays.whiteOut(1f, 5f)
        step(0.01f)
        assertEquals(listOf(own), scene.findByTag(DamageOverlay.NAME))
        assertTrue(shown(DamageOverlay.NAME))

        scene.isRunning = false
        step(0.01f)
        player.requireComponent<HealthComponent>().current = 100f
        scene.isRunning = true
        step(0.01f)
        assertFalse(shown(DamageOverlay.NAME) || shown(WhiteOutOverlay.NAME))
    }

    @Test
    fun OverlayImages_ShipWithTheEngine_AndArePackedWithAnythingThatHasHealth() {
        val resolver = EngineDefaultResolver()
        EngineDefaults.Overlays.ALL.forEach { assertNotNull(resolver.resolve(it), it) }
        val packed = EngineDefaults.IMPLIED_BY_COMPONENT[HealthComponent::class.java.name]
        assertEquals(EngineDefaults.Overlays.ALL, packed)
    }
}
