package com.pafoid.skate.game.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.events.BreathChanged
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIProgressBarComponent
import com.pafoid.skate.engine.ui.UITextComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.util.Properties

/** GPL-68 (GPL-29 §6A): the HUD breath meter shows, warns and hides for the controlled character only. */
class BreathMeterHudTest {
    private val dt = 1f / 60f
    private val events = EventSystem()
    private val hud = SkateHudSystem(events)
    private val scene = Scene("MainScene")
    private val player = GameObject("Swimmer").addComponent(PlayerController()).addComponent(InputStateComponent(source = InputSource.LOCAL))
    private val other = GameObject("Npc").addComponent(PlayerController()).addComponent(InputStateComponent(source = InputSource.NONE))

    init {
        scene.addChild(player)
        scene.addChild(other)
        scene.addChild(PrefabsGenerator(io.mockk.mockk(relaxed = true)).spawnHud())
        hud.init(scene)
        scene.isRunning = true
    }

    private val meter get() = scene.findFirstByName(GameUi.BREATH_NAME)!!
    private val shown get() = meter.getComponent<UIElementComponent>()!!.visible
    private val bar get() = meter.getComponent<UIProgressBarComponent>()!!
    private val label get() = scene.findFirstByName(GameUi.BREATH_LABEL_NAME)!!.getComponent<UITextComponent>()!!

    private fun breath(body: GameObject, fraction: Float, warning: Boolean = false) {
        events.publish(BreathChanged(body, fraction, warning))
        hud.update(dt)
    }

    @Test
    fun TheMeter_ShowsBelowFull_WarnsBelowTheThreshold_AndHidesWhenFull() {
        hud.update(dt)
        assertFalse(shown, "hidden at the start")
        assertEquals("", label.key)

        breath(player, 0.8f)
        assertTrue(shown)
        assertEquals(0.8f, bar.value)
        assertEquals(HUD_BREATH_KEY, label.key)
        val normal = org.joml.Vector4f(bar.fillColor)

        breath(player, 0.2f, warning = true)
        assertTrue(hud.breathWarning)
        assertTrue(bar.fillColor.x > 0.9f && bar.fillColor != normal, "the warning colour: ${bar.fillColor}")

        breath(player, 0.5f)
        assertEquals(normal, bar.fillColor, "back to normal above the warning")

        breath(player, 1f)
        assertFalse(shown, "full: hidden")
        assertNull(hud.breathFill)
        assertEquals("", label.key)
    }

    @Test
    fun AnotherCharactersBreath_IsNotShown() {
        breath(other, 0.3f)
        assertFalse(shown)
        assertNull(hud.breathFill)
    }

    @Test
    fun TheMeter_HidesWhenTheSwimmerIsNoLongerControlled() {
        breath(player, 0.4f)
        assertTrue(shown)
        player.getComponent<InputStateComponent>()!!.source = InputSource.NONE
        hud.update(dt)
        assertFalse(shown)
    }

    @Test
    fun TheLabel_IsInEnglishAndFrench() {
        fun table(name: String) = Properties().also { p -> File("assets/Data/strings/game/$name").reader(Charsets.UTF_8).use(p::load) }
        assertEquals("Breath", table("hud.properties").getProperty(HUD_BREATH_KEY))
        assertEquals("Souffle", table("hud_fr.properties").getProperty(HUD_BREATH_KEY))
    }
}
