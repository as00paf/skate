package com.pafoid.skate.engine.render.particles

import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.terrain.TerrainLayout
import com.pafoid.skate.engine.terrain.TerrainMacro
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import org.joml.Matrix4f
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SurfaceParticlesTest {

    @Test
    fun everyParticlesIdOfTheBuiltInSurfaces_LoadsAPreset() {
        val surfaces = SurfaceTypes.GENERAL + SurfaceTypes.SKATE
        val ids = surfaces.map { it.particles }.filter { it.isNotEmpty() }.toSet()
        assertEquals(setOf("sand_puff", "snow_spray", "dirt_kick", "water_splash", "grind_sparks", "concrete_dust", "brick_dust"), ids)
        for (s in surfaces) {
            if (s.particles.isEmpty()) assertNull(SurfaceParticles.of(s), s.id) else assertTrue(SurfaceParticles.of(s) != null, s.id)
        }
        assertSame(SurfaceParticles.SAND_PUFF, SurfaceParticles.of(SurfaceTypes.SAND))
        assertSame(SurfaceParticles.GRIND_SPARKS, SurfaceParticles.of(SurfaceTypes.COPING))
        assertSame(SurfaceParticles.CONCRETE_DUST, SurfaceParticles.of("Dust"), "aliases, any case")
        assertNull(SurfaceParticles.of("no_such_effect"), "an unknown id raises nothing")
    }

    @Test
    fun presetsAreValidBursts() {
        for ((id, p) in SurfaceParticles.presets) {
            assertTrue(p.count in 1..DustPreset.MAX_PARTICLES, id)
            assertTrue(p.speedMin <= p.speedMax && p.lifetimeMin <= p.lifetimeMax && p.lifetimeMin > 0f, id)
            assertTrue(p.tint in 0f..1f, id)
            assertEquals(0f, p.endColor.w, id) // fades out
        }
        assertTrue(SurfaceParticles.GRIND_SPARKS.additive)
        assertEquals(0f, SurfaceParticles.GRIND_SPARKS.tint, "hot sparks keep their colour")
        assertEquals(0f, SurfaceParticles.WATER_SPLASH.tint, "water is not the ground's colour")
    }

    @Test
    fun emit_TintsByTheGroundColour_AndPlaysTheBurst() {
        val red = Vector3f(0.8f, 0.2f, 0.1f)
        val plain = ParticleEmitter().also { assertTrue(SurfaceParticles.emit(it, SurfaceTypes.SAND, 1f, 7)) }
        val tinted = ParticleEmitter().also { assertTrue(SurfaceParticles.emit(it, SurfaceTypes.SAND, 1f, 7, red)) }
        val p = SurfaceParticles.SAND_PUFF
        assertEquals(p.startColor, plain.startColor)
        val k = p.tint
        assertEquals(p.startColor.x + (red.x - p.startColor.x) * k, tinted.startColor.x, 1e-6f)
        assertEquals(p.startColor.z + (red.z - p.startColor.z) * k, tinted.startColor.z, 1e-6f)
        assertEquals(p.endColor.y + (red.y - p.endColor.y) * k, tinted.endColor.y, 1e-6f)
        assertEquals(p.startColor.w, tinted.startColor.w, "alpha is not tinted")
        assertTrue(tinted.runtime.playing)
        assertEquals(p.count, tinted.burstCount)
        assertEquals(7, tinted.seed)

        ParticleSimulator.step(tinted, tinted.runtime, 0.01f, Matrix4f())
        assertEquals(p.count, tinted.runtime.pool.count)
        val c = ParticleSimulator.colorAt(tinted, 0f, Vector4f())
        assertEquals(tinted.startColor.x, c.x, 1e-6f)

        val sparks = ParticleEmitter().also { SurfaceParticles.emit(it, SurfaceTypes.METAL, 1f, 1, red) }
        assertEquals(SurfaceParticles.GRIND_SPARKS.startColor, sparks.startColor)
        assertTrue(sparks.additive)
    }

    @Test
    fun emit_WithOnePooledEmitter_LightsDustAndWaterButNotSparks() {
        val pooled = ParticleEmitter()
        val surfaces = listOf(SurfaceTypes.METAL to false, SurfaceTypes.SAND to true, SurfaceTypes.COPING to false)
        for ((surface, lit) in surfaces) {
            assertTrue(SurfaceParticles.emit(pooled, surface, 1f, 1))
            assertEquals(lit, pooled.lit, surface.id)
        }
        DustPresets.GLASS.applyTo(pooled, 1f, 1)
        assertTrue(pooled.lit && pooled.additive, "glass adds light it reflects")
    }

    @Test
    fun emit_OnASurfaceWithoutParticles_LeavesTheEmitterAlone() {
        val e = ParticleEmitter(burstCount = 3)
        assertFalse(SurfaceParticles.emit(e, SurfaceTypes.GRASS, 1f, 1, Vector3f(1f)))
        assertEquals(3, e.burstCount)
        assertFalse(e.runtime.playing)
    }

    @Test
    fun macroColorAt_FiltersBetweenTexelCentres_AndClampsAtTheEdges() {
        val layout = TerrainLayout(64f, 1f, 32)
        fun rgb(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }
        val macro = TerrainMacro(2, 2, 32f, rgb(255, 0, 0, 0, 0, 255, 0, 255, 0, 255, 255, 255))
        val out = Vector3f()
        assertEquals(Vector3f(1f, 0f, 0f), SurfaceParticles.macroColorAt(macro, layout, -16f, -16f, out), "texel (0, 0) centre")
        assertEquals(Vector3f(1f, 0f, 0f), SurfaceParticles.macroColorAt(macro, layout, -40f, -40f, out), "clamped outside")
        assertEquals(Vector3f(0f, 0f, 1f), SurfaceParticles.macroColorAt(macro, layout, 16f, -16f, out), "texel (1, 0)")
        SurfaceParticles.macroColorAt(macro, layout, 0f, -16f, out)
        assertEquals(0.5f, out.x, 1e-6f); assertEquals(0f, out.y, 1e-6f); assertEquals(0.5f, out.z, 1e-6f)
        SurfaceParticles.macroColorAt(macro, layout, 0f, 0f, out)
        assertEquals(0.5f, out.x, 1e-6f); assertEquals(0.5f, out.y, 1e-6f); assertEquals(0.5f, out.z, 1e-6f)
    }
}
