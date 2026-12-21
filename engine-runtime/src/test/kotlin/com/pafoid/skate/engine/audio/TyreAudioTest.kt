package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.ecs.components.WheelState
import com.pafoid.skate.engine.terrain.surface.SurfaceType
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import org.joml.Vector3f
import org.joml.Vector3fc
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI

class TyreAudioTest {

    private val byId: (String?, Vector3fc) -> SurfaceType =
        { id, _ -> id?.let { SurfaceTypes.find(it) } ?: SurfaceTypes.DEFAULT }
    private val radius: (Int) -> Float = { 0.5f }

    private fun wheel(surface: String?, load: Float, spin: Float = 0f, x: Float = 0f, grounded: Boolean = true) =
        WheelState().also {
            it.grounded = grounded
            it.contactSurface = surface
            it.load = load
            it.angularVelocity = spin
            it.contactPoint.set(x, 0f, 0f)
        }

    private fun aggregate(wheels: List<WheelState>, chassisSpeed: Float = 0f) =
        TyreAudio.aggregate(wheels, radius, chassisSpeed, byId, TyreContact())

    @Test
    fun `the two surfaces carrying the most load win, weighted by their share of it`() {
        val c = aggregate(listOf(
            wheel("asphalt", 4000f), wheel("asphalt", 4000f), wheel("gravel", 3000f), wheel("grass", 1000f),
        ))
        assertTrue(c.grounded)
        assertEquals(SurfaceTypes.ASPHALT.id, c.first.id)
        assertEquals(8000f / 12000f, c.firstWeight, 1e-5f)
        assertEquals(SurfaceTypes.GRAVEL.id, c.second.id)
        assertEquals(3000f / 12000f, c.secondWeight, 1e-5f)
    }

    @Test
    fun `one surface under every wheel is heard alone`() {
        val c = aggregate(List(4) { wheel("dirt", 3000f) })
        assertEquals(SurfaceTypes.DIRT.id, c.first.id)
        assertEquals(1f, c.firstWeight, 1e-6f)
        assertEquals(0f, c.secondWeight)
    }

    @Test
    fun `airborne wheels count for nothing, and a car in the air is not grounded`() {
        val c = aggregate(listOf(wheel("sand", 3000f), wheel("asphalt", 9000f, grounded = false)))
        assertEquals(SurfaceTypes.SAND.id, c.first.id)
        assertEquals(1f, c.firstWeight, 1e-6f)
        assertFalse(aggregate(List(4) { wheel(null, 0f, grounded = false) }).grounded)
    }

    @Test
    fun `wheels reporting no load still count, equally`() {
        val c = aggregate(listOf(wheel("snow", 0f), wheel("water", 0f)))
        assertEquals(0.5f, c.firstWeight, 1e-6f)
        assertEquals(0.5f, c.secondWeight, 1e-6f)
    }

    @Test
    fun `a null surface is looked up at the wheel's contact point`() {
        val seen = mutableListOf<Vector3f>()
        val terrain: (String?, Vector3fc) -> SurfaceType = { id, p ->
            if (id == null) SurfaceTypes.GRASS.also { seen += Vector3f(p) } else SurfaceTypes.ASPHALT
        }
        val c = TyreAudio.aggregate(listOf(wheel(null, 1000f, x = 3f)), radius, 0f, terrain, TyreContact())
        assertEquals(SurfaceTypes.GRASS.id, c.first.id)
        assertEquals(listOf(Vector3f(3f, 0f, 0f)), seen)
    }

    @Test
    fun `the position is the load-weighted centre of the grounded contacts`() {
        val c = aggregate(listOf(
            wheel("asphalt", 3000f, x = 0f), wheel("asphalt", 1000f, x = 4f),
            wheel("asphalt", 9000f, x = 100f, grounded = false),
        ))
        assertEquals(1f, c.position.x, 1e-5f)
    }

    @Test
    fun `speed is the mean surface speed of the grounded wheels`() {
        val c = aggregate(listOf(
            wheel("asphalt", 1f, spin = 20f), wheel("asphalt", 1f, spin = -40f),
            wheel("asphalt", 1f, spin = 100f, grounded = false),
        ))
        assertEquals(15f, c.speed, 1e-5f)
    }

    @Test
    fun `slip is the largest slip speed, so one locked or spinning wheel makes the car skid`() {
        val rolling = wheel("asphalt", 1f, spin = 20f)
        val locked = wheel("asphalt", 1f, spin = 0f)
        val c = aggregate(listOf(rolling, locked), chassisSpeed = 10f)
        assertEquals(10f, c.slip, 1e-4f)
    }

    @Test
    fun `slip speed is zero when rolling straight, sideways speed in a slide, and wheel speed in a burnout`() {
        assertEquals(0f, TyreAudio.slipSpeed(10f, 10f, 0f), 1e-5f)
        assertEquals(10f, TyreAudio.slipSpeed(0f, 10f, (PI / 2).toFloat()), 1e-4f)
        assertEquals(8f, TyreAudio.slipSpeed(8f, 0f, 0f), 1e-5f)
        assertEquals(0f, TyreAudio.slipSpeed(0f, 0f, 0f), "a parked car does not skid")
    }

    @Test
    fun `skid level is silent in normal grip and full past the full slip`() {
        val config = SurfaceAudioConfig(minSkidSlip = 1f, fullSkidSlip = 5f)
        assertEquals(0f, TyreAudio.skidLevel(0.8f, config))
        assertEquals(0.5f, TyreAudio.skidLevel(3f, config), 1e-6f)
        assertEquals(1f, TyreAudio.skidLevel(9f, config))
    }

    @Test
    fun `the contact is reused frame to frame without keeping old surfaces`() {
        val out = TyreContact()
        TyreAudio.aggregate(listOf(wheel("gravel", 1f)), radius, 0f, byId, out)
        TyreAudio.aggregate(listOf(wheel("sand", 1f)), radius, 0f, byId, out)
        assertEquals(SurfaceTypes.SAND.id, out.first.id)
        assertEquals(1f, out.firstWeight, 1e-6f)
    }
}
