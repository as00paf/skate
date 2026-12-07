package com.pafoid.skate.engine.terrain.surface

import com.pafoid.skate.engine.render.material.DEFAULT_MATERIAL_SURFACE
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.util.Properties

/** REN-60 (REN-44 §3.1, §10): the built-in surface registry and its defaults. */
class SurfaceTypesTest {
    @Test
    fun Registry_Has13GeneralAnd6SkateSurfaces_WithUniqueIds() {
        assertEquals(
            listOf("concrete", "asphalt", "wood", "metal", "grass", "dirt", "gravel", "sand", "snow", "ice", "mud", "rock", "water"),
            SurfaceTypes.GENERAL.map { it.id },
        )
        assertEquals(listOf("park_concrete", "coping", "plywood", "brick", "tile", "carpet"), SurfaceTypes.SKATE.map { it.id })
        assertEquals(19, SurfaceTypes.ALL.map { it.id }.toSet().size)
        SurfaceTypes.ALL.forEach { assertSame(it, SurfaceTypes[it.id]) }
    }

    @Test
    fun UnknownIds_ReadAsConcrete_TheMaterialDefault() {
        assertEquals(DEFAULT_MATERIAL_SURFACE, SurfaceTypes.DEFAULT.id)
        assertSame(SurfaceTypes.CONCRETE, SurfaceTypes["lava"])
        assertSame(SurfaceTypes.CONCRETE, SurfaceTypes[""])
        assertNull(SurfaceTypes.find("lava"))
    }

    @Test
    fun SandAndSnow_MatchTheDesignNote() {
        with(SurfaceTypes.SAND) {
            assertEquals(0.55f, friction); assertEquals(0.35f, rollingResistance); assertEquals(0.04f, sinkDepth); assertEquals(0.3f, skateGrip)
            assertFalse(pushable); assertEquals(SurfaceDeform.TRAIL, deform); assertEquals(600f, trailRecoverySeconds)
            assertEquals("surface.sand", audio); assertEquals("sand_puff", particles)
        }
        with(SurfaceTypes.SNOW) {
            assertEquals(0.12f, friction); assertEquals(0.08f, rollingResistance); assertEquals(0.12f, sinkDepth); assertEquals(0.15f, skateGrip)
            assertEquals(SurfaceType.NEVER, trailRecoverySeconds); assertEquals("snow_spray", particles); assertEquals(0.3f, sparkle)
        }
    }

    @Test
    fun SkateSurfaces_MatchTheDesignTable() {
        val table = mapOf(
            "park_concrete" to listOf(0.65f, 0.010f, 1.0f), "coping" to listOf(0.25f, 0.015f, 0.8f), "plywood" to listOf(0.55f, 0.015f, 0.95f),
            "brick" to listOf(0.7f, 0.06f, 0.9f), "tile" to listOf(0.5f, 0.025f, 0.85f), "carpet" to listOf(0.9f, 0.45f, 0.6f),
        )
        SurfaceTypes.SKATE.forEach { s ->
            assertEquals(table.getValue(s.id), listOf(s.friction, s.rollingResistance, s.skateGrip), s.id)
            assertEquals(s.id != "carpet", s.pushable, s.id)
            assertEquals(SurfaceDeform.NONE, s.deform, s.id)
        }
    }

    @Test
    fun EverySurface_HasSaneValues_AndItsOwnDebugColor() {
        SurfaceTypes.ALL.forEach { s ->
            assertTrue(s.friction in 0f..1f && s.rollingResistance in 0f..1f && s.skateGrip in 0f..1f && s.sinkDepth >= 0f, s.id)
            assertTrue(s.wetness in 0f..1f && s.sparkle in 0f..1f, s.id)
            assertEquals("surface.${s.id}", s.audio)
            assertEquals(s.deform != SurfaceDeform.NONE, s.trailRecoverySeconds > 0f, "${s.id}: deformable surfaces recover")
        }
        assertEquals(SurfaceTypes.ALL.size, SurfaceTypes.ALL.map { it.debugColor }.toSet().size, "the debug view tells every surface apart")
        assertEquals(1f, SurfaceTypes.SNOW.debugRed); assertEquals(0x1E / 255f, SurfaceTypes.WATER.debugRed)
    }

    @Test
    fun SlipperyAndSoftSurfaces_RankAsExpected() {
        assertTrue(SurfaceTypes.ICE.friction < SurfaceTypes.SNOW.friction && SurfaceTypes.SNOW.friction < SurfaceTypes.SAND.friction)
        assertTrue(SurfaceTypes.SAND.rollingResistance > SurfaceTypes.CONCRETE.rollingResistance * 10)
        assertTrue(SurfaceTypes.PARK_CONCRETE.rollingResistance < SurfaceTypes.CONCRETE.rollingResistance)
    }

    @Test
    fun EverySurface_HasAnEditorNameInEnglishAndFrench() {
        val dir = File("src/main/resources/editor/strings")
        fun table(name: String) = Properties().also { p -> File(dir, name).reader(Charsets.UTF_8).use(p::load) }
        val missing = listOf("components.properties", "components_fr.properties").flatMap { f ->
            val t = table(f)
            SurfaceTypes.ALL.map { "component.TerrainComponent.surface.${it.id}" }.filter { t.getProperty(it).isNullOrBlank() }.map { "$f $it" }
        }
        assertEquals(emptyList<String>(), missing)
    }
}
