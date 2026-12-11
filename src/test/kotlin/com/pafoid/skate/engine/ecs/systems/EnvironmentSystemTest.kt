package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.config.EnvironmentPreset
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.hasComponent
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class EnvironmentSystemTest {

    private val stringManager: StringManager = mockk()

    private fun createTestScene(): Scene {
        return Scene("TestScene")
    }

    @Test
    fun `EnvironmentSystem initializes without config`() {
        val system = EnvironmentSystem()

        assertNotNull(system, "System should be created")
    }

    @Test
    fun `EnvironmentSystem has EARLY execution priority`() {
        val system = EnvironmentSystem()

        val priority = system.priority

        assertEquals(SystemManager.ExecutionPriority.EARLY, priority, "System should run EARLY")
    }

    @Test
    fun `applyPreset FOGGY sets fog density`() {
        val component = EnvironmentComponent()

        component.applyPreset(EnvironmentPreset.FOGGY)

        assertEquals(0.04f, component.fogDensity, 0.001f)
    }

    @Test
    fun `applyPreset CLEAR_DAY sets correct values`() {
        val component = EnvironmentComponent()

        component.applyPreset(EnvironmentPreset.CLEAR_DAY)

        assertEquals(0.6f, component.skyColor.x, 0.0001f)
        assertEquals(0.7f, component.skyColor.y, 0.0001f)
        assertEquals(0.9f, component.skyColor.z, 0.0001f)
        assertEquals(0.004f, component.fogDensity, 0.0001f)
    }

    @Test
    fun `applyPreset SUNSET sets warm colors`() {
        val component = EnvironmentComponent()

        component.applyPreset(EnvironmentPreset.SUNSET)

        assertEquals(0.9f, component.skyColor.x, 0.0001f)
        assertEquals(0.5f, component.skyColor.y, 0.0001f)
        assertEquals(0.3f, component.skyColor.z, 0.0001f)
    }

    @Test
    fun `applyPreset NO_FOG disables fog`() {
        val component = EnvironmentComponent()

        component.applyPreset(EnvironmentPreset.NO_FOG)

        assertEquals(0.0f, component.fogDensity, 0.0001f)
    }

    @Test
    fun `reset restores Scene's component to default values`() {
        val system = EnvironmentSystem()
        val scene = createTestScene()
        val component = EnvironmentComponent()
        scene.addComponent(component)
        system.init(scene)
        component.applyPreset(EnvironmentPreset.FOGGY)

        system.reset()

        assertEquals(0.0f, component.fogDensity, 0.0001f)
        assertEquals(0.0f, component.fogHeightFalloff, 0.0001f)
    }

    @Test
    fun `reset does nothing if Scene has no component`() {
        val system = EnvironmentSystem()
        val scene = createTestScene()
        system.init(scene)

        system.reset()

        assertFalse(scene.hasComponent<EnvironmentComponent>())
    }

    @Test
    fun `EnvironmentComponent renderSky and renderFog default to true`() {
        val component = EnvironmentComponent()

        assertTrue(component.renderSky, "renderSky should default to true")
        assertTrue(component.renderFog, "renderFog should default to true")
    }

    @Test
    fun `EnvironmentComponent reset restores render toggles to true`() {
        val component = EnvironmentComponent().apply {
            renderSky = false
            renderFog = false
        }

        component.reset()

        assertTrue(component.renderSky)
        assertTrue(component.renderFog)
    }

    @Test
    fun `EnvironmentComponent renderSky and renderFog can be toggled independently`() {
        val component = EnvironmentComponent()

        component.renderSky = false
        component.renderFog = true
        assertFalse(component.renderSky)
        assertTrue(component.renderFog)

        component.renderSky = true
        component.renderFog = false
        assertTrue(component.renderSky)
        assertFalse(component.renderFog)

        component.renderSky = false
        component.renderFog = false
        assertFalse(component.renderSky)
        assertFalse(component.renderFog)
    }

    @Test
    fun `fog cycle button cycles the scene fog when clicked (REN-09)`() {
        val system = EnvironmentSystem()
        val scene = createTestScene()
        val component = EnvironmentComponent(renderFog = false, fogCycleButton = "FogToggle")
        scene.addComponent(component)
        val button = com.pafoid.skate.engine.ui.UIButtonComponent("showcase.fog_toggle")
        scene.addChild(com.pafoid.skate.engine.ecs.GameObject("FogToggle").addComponent(button))
        system.init(scene)

        system.update(0f)
        button.onClick!!.invoke()

        assertEquals(true, component.renderFog)
        assertEquals(com.pafoid.skate.engine.ecs.config.FogMode.LINEAR, component.fogMode)
    }

    @Test
    fun `system applyPreset reaches the scene component`() {
        val system = EnvironmentSystem()
        val scene = createTestScene()
        val component = EnvironmentComponent()
        scene.addComponent(component)
        system.init(scene)

        system.applyPreset(EnvironmentPreset.FOGGY)

        assertEquals(0.04f, component.fogDensity, 0.001f)
    }

    @Test
    fun `fog cycle button acts on the current component after it is replaced`() {
        val system = EnvironmentSystem()
        val scene = createTestScene()
        scene.addComponent(EnvironmentComponent(renderFog = false, fogCycleButton = "FogToggle"))
        val button = com.pafoid.skate.engine.ui.UIButtonComponent("showcase.fog_toggle")
        scene.addChild(com.pafoid.skate.engine.ecs.GameObject("FogToggle").addComponent(button))
        system.init(scene)
        system.update(0f)

        val replacement = EnvironmentComponent(renderFog = false, fogCycleButton = "FogToggle")
        scene.addComponent(replacement)
        button.onClick!!.invoke()

        assertTrue(replacement.renderFog)
    }
}
