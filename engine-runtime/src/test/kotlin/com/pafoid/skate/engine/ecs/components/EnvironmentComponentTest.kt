package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.ecs.config.EnvironmentPreset
import com.pafoid.skate.engine.ecs.config.FogMode
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class EnvironmentComponentTest {

    private val epsilon = 0.0001f

    @Test
    fun `reset restores all properties to default values`() {
        val component = EnvironmentComponent().apply {
            skyColor.set(1.0f, 0.0f, 0.0f)
            skyTint.set(0.5f, 0.5f, 0.5f)
            skyExposure = 5.0f
            skyRotation = 180.0f
            fogColor.set(0.0f, 0.0f, 0.0f)
            fogDensity = 0.1f
            fogMode = FogMode.LINEAR
            fogHeightFalloff = 0.5f
            renderSky = false
            renderFog = false
        }

        component.reset()

        assertEquals(0.6f, component.skyColor.x, epsilon)
        assertEquals(0.7f, component.skyColor.y, epsilon)
        assertEquals(0.9f, component.skyColor.z, epsilon)
        assertEquals(1.0f, component.skyTint.x, epsilon)
        assertEquals(1.0f, component.skyTint.y, epsilon)
        assertEquals(1.0f, component.skyTint.z, epsilon)
        assertEquals(1.0f, component.skyExposure, epsilon)
        assertEquals(0.0f, component.skyRotation, epsilon)

        assertEquals(0.8f, component.fogColor.x, epsilon)
        assertEquals(0.8f, component.fogColor.y, epsilon)
        assertEquals(0.8f, component.fogColor.z, epsilon)
        assertEquals(0.0f, component.fogDensity, epsilon)
        assertEquals(FogMode.EXP2, component.fogMode)
        assertEquals(0f, component.fogHeightFalloff, epsilon)

        assertTrue(component.renderSky)
        assertTrue(component.renderFog)
    }

    @Test
    fun `reset creates new Vector3f instances`() {
        val component = EnvironmentComponent()
        val originalSkyColor = component.skyColor
        val originalFogColor = component.fogColor

        component.skyColor.set(1.0f, 1.0f, 1.0f)
        component.fogColor.set(0.0f, 0.0f, 0.0f)
        component.reset()

        assertNotEquals(1.0f, originalSkyColor.x, epsilon, "Original reference should not change")
        assertNotEquals(0.0f, originalFogColor.x, epsilon, "Original reference should not change")
    }

    @Test
    fun `applyPreset CLEAR_DAY sets appropriate values`() {
        val component = EnvironmentComponent()

        component.applyPreset(EnvironmentPreset.CLEAR_DAY)

        assertEquals(0.6f, component.skyColor.x, epsilon)
        assertEquals(0.7f, component.skyColor.y, epsilon)
        assertEquals(0.9f, component.skyColor.z, epsilon)
        assertEquals(0.004f, component.fogDensity, 0.0001f)
        assertTrue(component.renderSky)
        assertTrue(component.renderFog)
    }

    @Test
    fun `applyPreset CLOUDY sets overcast values`() {
        val component = EnvironmentComponent()

        component.applyPreset(EnvironmentPreset.CLOUDY)

        assertEquals(0.5f, component.skyColor.x, epsilon)
        assertEquals(0.5f, component.skyColor.y, epsilon)
        assertEquals(0.5f, component.skyColor.z, epsilon)
        assertEquals(FogMode.EXP, component.fogMode)
        assertEquals(0.01f, component.fogDensity, 0.001f)
    }

    @Test
    fun `applyPreset FOGGY sets dense fog values`() {
        val component = EnvironmentComponent()

        component.applyPreset(EnvironmentPreset.FOGGY)

        assertEquals(0.04f, component.fogDensity, 0.001f)
        assertTrue(component.fogHeightFalloff > 0f, "Foggy is ground (height) fog")
    }

    @Test
    fun `applyPreset SUNSET sets warm color values`() {
        val component = EnvironmentComponent()

        component.applyPreset(EnvironmentPreset.SUNSET)

        assertEquals(0.9f, component.skyColor.x, epsilon)
        assertEquals(0.5f, component.skyColor.y, epsilon)
        assertEquals(0.3f, component.skyColor.z, epsilon)
    }

    @Test
    fun `applyPreset NO_FOG disables fog`() {
        val component = EnvironmentComponent()

        component.applyPreset(EnvironmentPreset.NO_FOG)

        assertEquals(0.0f, component.fogDensity, epsilon)
    }

    @Test
    fun `modifying skyColor does not affect other Vector3f properties`() {
        val component = EnvironmentComponent()
        val originalFogColor = Vector3f(component.fogColor)

        component.skyColor.set(1.0f, 0.0f, 0.0f)

        assertEquals(originalFogColor.x, component.fogColor.x, epsilon)
        assertEquals(originalFogColor.y, component.fogColor.y, epsilon)
        assertEquals(originalFogColor.z, component.fogColor.z, epsilon)
    }

    @Test
    fun `modifying fogColor does not affect skyColor`() {
        val component = EnvironmentComponent()
        val originalSkyColor = Vector3f(component.skyColor)

        component.fogColor.set(0.0f, 0.0f, 0.0f)

        assertEquals(originalSkyColor.x, component.skyColor.x, epsilon)
        assertEquals(originalSkyColor.y, component.skyColor.y, epsilon)
        assertEquals(originalSkyColor.z, component.skyColor.z, epsilon)
    }
}
