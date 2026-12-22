package com.pafoid.skate.engine.assets.defaults

import com.pafoid.skate.engine.audio.SurfaceSounds
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class EngineDefaultsSoundsTest {

    private val engineRoot = File(System.getProperty("user.dir"))

    @Test
    fun Sounds_ListTheSurfacePlaceholders() {
        assertEquals(SurfaceSounds.ALL_PLACEHOLDERS, EngineDefaults.Sounds.SURFACES)
        val sets = "18 surfaces and 2 overlays, 7 clips each, 2 grinds, 8 tyre and skid pairs"
        assertEquals(158, EngineDefaults.Sounds.SURFACES.size, sets)
        assertTrue("engine:Sounds/Surfaces/sand/footstep_01.wav" in EngineDefaults.Sounds.SURFACES)
        assertTrue("engine:Sounds/Surfaces/puddle/footstep_01.wav" in EngineDefaults.Sounds.SURFACES)
        assertTrue(EngineDefaults.Sounds.ALL.containsAll(EngineDefaults.Sounds.SURFACES))
        assertTrue(EngineDefaults.CATALOG.containsAll(EngineDefaults.Sounds.SURFACES), "catalog defaults: copied and packed")
    }

    @Test
    fun SurfacePlaceholders_ShipWithTheEngine() {
        val missing = EngineDefaults.Sounds.SURFACES.filterNot { File(engineRoot, "assets/" + EngineDefaults.logicalPath(it)).isFile }
        assertEquals(emptyList<String>(), missing)
    }
}
