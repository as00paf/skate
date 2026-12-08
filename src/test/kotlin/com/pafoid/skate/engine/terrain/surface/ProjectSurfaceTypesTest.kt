package com.pafoid.skate.engine.terrain.surface

import com.pafoid.skate.engine.assets.surface.ProjectSurfaces
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** REN-71: SurfaceTypes reads the open project's `.sksurface` files before the built-ins. */
class ProjectSurfaceTypesTest {
    @BeforeEach fun setUp() = ProjectSurfaces.reset()
    @AfterEach fun tearDown() = ProjectSurfaces.reset()

    private fun loadProject() = ProjectSurfaces.load(
        listOf(
            "Assets/Data/Surfaces/sand.sksurface" to """{ "id": "sand", "friction": 0.4 }""",
            "Assets/Data/Surfaces/clay.sksurface" to """{ "id": "clay", "base": "mud", "sinkDepth": 0.06 }""",
        ),
    )

    @Test
    fun ProjectSurface_OverridesABuiltIn_AndAddsANewId() {
        assertSame(SurfaceTypes.SAND, SurfaceTypes["sand"])
        assertNull(SurfaceTypes.find("clay"))
        val builtIns = SurfaceTypes.ALL.size

        loadProject()

        val sand = SurfaceTypes["sand"]
        assertEquals(0.4f, sand.friction, "the project's sand")
        assertEquals(SurfaceTypes.SAND.sinkDepth, sand.sinkDepth, "the rest from the built-in")
        val clay = SurfaceTypes.find("clay")!!
        assertEquals(0.06f, clay.sinkDepth)
        assertEquals(SurfaceTypes.MUD.friction, clay.friction)
        assertSame(SurfaceTypes.ICE, SurfaceTypes["ice"], "not overridden")

        // ALL: the override in sand's place, the new id after the built-ins
        val all = SurfaceTypes.ALL
        assertEquals(builtIns + 1, all.size)
        assertSame(sand, all[SurfaceTypes.BUILT_IN.indexOf(SurfaceTypes.SAND)])
        assertSame(clay, all.last())

        // Unloading the project brings the built-ins back
        ProjectSurfaces.load(emptyList())
        assertSame(SurfaceTypes.SAND, SurfaceTypes["sand"])
        assertNull(SurfaceTypes.find("clay"))
        assertEquals(builtIns, SurfaceTypes.ALL.size)
    }

    @Test
    fun ReloadingAnOverride_StartsFromTheBuiltIn_NotTheOldOverride() {
        loadProject()
        ProjectSurfaces.load(listOf("sand.sksurface" to """{ "id": "sand", "sinkDepth": 0.02 }"""))
        val sand = SurfaceTypes["sand"]
        assertEquals(SurfaceTypes.SAND.friction, sand.friction, "the friction override was removed")
        assertEquals(0.02f, sand.sinkDepth)
    }

    @Test
    fun Trails_KeepTheirSurface_ByCode_AcrossOverridesAndNewIds() {
        loadProject()
        val store = TrailStore()
        val clay = SurfaceTypes.find("clay")!!
        store.stamp(0f, 0f, 1f, 0f, 0.2f, 1f, TrailStampKind.WHEEL, 0f) { _, _ -> clay }
        store.stamp(5f, 0f, 6f, 0f, 0.2f, 1f, TrailStampKind.WHEEL, 0f) { _, _ -> SurfaceTypes["sand"] }
        val seen = HashSet<String>()
        store.forEachTile { t ->
            for (j in 0 until TrailStore.TILE_TEXELS) for (i in 0 until TrailStore.TILE_TEXELS) t.surfaceAt(i, j)?.let { seen += it.id }
        }
        assertEquals(setOf("clay", "sand"), seen)

        // The project drops clay: its texels read as no surface instead of failing
        ProjectSurfaces.load(emptyList())
        assertNull(SurfaceTypes.byCode(SurfaceTypes.BUILT_IN.size + 1))
        assertEquals(SurfaceTypes.BUILT_IN.indexOf(SurfaceTypes.SAND) + 1, SurfaceTypes.code(SurfaceTypes.SAND))
    }
}
