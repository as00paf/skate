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
import kotlin.math.cos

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
    fun `slips are the largest of any wheel, so one locked or spinning wheel makes the car skid`() {
        val rolling = wheel("asphalt", 1f, spin = 20f)
        val locked = aggregate(listOf(rolling, wheel("asphalt", 1f, spin = 0f)), chassisSpeed = 10f)
        assertEquals(1f, locked.lockSlip, 1e-4f)
        assertEquals(0f, locked.spinSlip, 1e-4f)
        val spinning = aggregate(listOf(rolling, wheel("asphalt", 1f, spin = 60f)), chassisSpeed = 10f)
        assertEquals(20f, spinning.spinSlip, 1e-4f)
        assertEquals(0f, spinning.lockSlip, 1e-4f)
    }

    private fun sliding(degrees: Float, speed: Float = 15f): TyreContact {
        val angle = Math.toRadians(degrees.toDouble()).toFloat()
        val tyre = wheel("asphalt", 1f, spin = speed * cos(angle) / 0.5f).also { it.lateralSlip = angle }
        return aggregate(listOf(tyre), chassisSpeed = speed)
    }

    @Test
    fun `a slide is silent up to 8 degrees of slip, audible just over it and full at 20`() {
        val config = SurfaceAudioConfig()
        assertEquals(0f, TyreAudio.skidLevel(sliding(3f), config))
        assertEquals(0f, TyreAudio.skidLevel(sliding(7.9f), config))
        assertTrue(TyreAudio.skidLevel(sliding(8.1f), config) >= 0.2f)
        assertTrue(TyreAudio.skidLevel(sliding(14f), config) > TyreAudio.skidLevel(sliding(9f), config))
        assertEquals(1f, TyreAudio.skidLevel(sliding(25f), config), 1e-6f)
    }

    @Test
    fun `mild wheelspin is silent, a burnout at a standstill is not`() {
        val config = SurfaceAudioConfig()
        fun spin(surplus: Float, speed: Float) =
            TyreAudio.skidLevel(aggregate(listOf(wheel("asphalt", 1f, spin = (speed + surplus) / 0.5f)), speed), config)
        assertEquals(0f, spin(5f, speed = 0f))
        assertEquals(0f, spin(5f, speed = 20f))
        assertEquals(1f, spin(20f, speed = 0f), 1e-6f)
    }

    @Test
    fun `locked wheels skid while the car moves, and a parked car does not`() {
        val config = SurfaceAudioConfig()
        fun locked(speed: Float) = TyreAudio.skidLevel(aggregate(listOf(wheel("asphalt", 1f)), speed), config)
        assertEquals(1f, locked(10f), 1e-6f)
        assertTrue(locked(2f) in 0.01f..0.9f)
        assertEquals(0f, locked(0f))
        assertEquals(0f, TyreAudio.skidLevel(sliding(80f, speed = 0.5f), config), "slip angles mean nothing at rest")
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
