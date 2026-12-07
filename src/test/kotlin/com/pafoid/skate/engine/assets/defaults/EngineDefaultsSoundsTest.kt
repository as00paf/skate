package com.pafoid.skate.engine.assets.defaults

import com.pafoid.skate.engine.audio.SurfaceSounds
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/** AST-59: the surface placeholder clips are engine defaults, so new projects and exports ship them. */
class EngineDefaultsSoundsTest {

    private val engineRoot = File(System.getProperty("user.dir"))

    @Test
    fun Sounds_ListTheSurfacePlaceholders() {
        assertEquals(SurfaceSounds.ALL_PLACEHOLDERS, EngineDefaults.Sounds.SURFACES)
        assertEquals(126, EngineDefaults.Sounds.SURFACES.size, "18 surfaces with sounds, 7 clips each")
        assertTrue("engine:Sounds/Surfaces/sand/footstep_01.wav" in EngineDefaults.Sounds.SURFACES)
        assertTrue(EngineDefaults.Sounds.ALL.containsAll(EngineDefaults.Sounds.SURFACES))
        assertTrue(EngineDefaults.CATALOG.containsAll(EngineDefaults.Sounds.SURFACES), "catalog defaults: copied and packed")
    }

    @Test
    fun SurfacePlaceholders_ShipWithTheEngine() {
        val missing = EngineDefaults.Sounds.SURFACES.filterNot { File(engineRoot, "assets/" + EngineDefaults.logicalPath(it)).isFile }
        assertEquals(emptyList<String>(), missing)
    }
}
