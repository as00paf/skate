package com.pafoid.skate.engine.terrain.surface

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** REN-61 (REN-44 §4.2, §10): the CPU trail store: stamping, decay by surface and scene override, memory cap, changes. */
class TrailStoreTest {
    private val sand = TrailSurfaceLookup { _, _ -> SurfaceTypes.SAND }
    private val snow = TrailSurfaceLookup { _, _ -> SurfaceTypes.SNOW }

    private fun TrailStore.disc(x: Float, z: Float, radius: Float = 0.2f, kind: TrailStampKind = TrailStampKind.FOOT, time: Float = 0f, lookup: TrailSurfaceLookup = sand) =
        stamp(x, z, x, z, radius, 1f, kind, time, lookup)

    @Test
    fun AStamp_SinksTheTexelsUnderIt_ToTheSurfacesSinkDepth_FallingOffToTheRim() {
        val store = TrailStore()
        assertTrue(store.disc(2.025f, 2.025f))
        assertEquals(SurfaceTypes.SAND.sinkDepth, store.depthAt(2.03f, 2.03f), 1e-4f, "the centre sinks fully")
        val rim = store.depthAt(2.175f, 2.025f)
        assertTrue(rim > 0f && rim < SurfaceTypes.SAND.sinkDepth * 0.5f, "near the rim it is shallow: $rim")
        assertEquals(0f, store.depthAt(2.5f, 2.5f))
        assertSame(SurfaceTypes.SAND, store.surfaceAt(2.03f, 2.03f))
        assertEquals(1, store.tileCount)
    }

    @Test
    fun Stamps_MaxBlend_AndACapsuleCoversItsWholeLength() {
        val store = TrailStore()
        store.disc(2.025f, 2.025f)
        assertFalse(store.stamp(2.025f, 2.025f, 2.025f, 2.025f, 0.2f, 0.3f, TrailStampKind.FOOT, 1f, sand), "a lighter stamp does not raise the ground")
        assertEquals(SurfaceTypes.SAND.sinkDepth, store.depthAt(2.03f, 2.03f), 1e-4f)

        store.stamp(1f, 2f, 9f, 2f, 0.1f, 0.5f, TrailStampKind.WHEEL, 0f, sand)
        for (x in listOf(1f, 3f, 5f, 8.9f)) assertEquals(SurfaceTypes.SAND.sinkDepth * 0.5f, store.depthAt(x + 0.025f, 2.025f), 0.004f, "along the wheel line at $x")
        assertEquals(3, store.tileCount, "a 4 m tile exists only where the ground was pressed")
    }

    @Test
    fun Stamps_IgnoreSurfacesThatDoNotDeform_AndWheelsLeaveNoPrintsOnDirt() {
        val store = TrailStore()
        val half = TrailSurfaceLookup { lx, _ -> if (lx < 0f) SurfaceTypes.SAND else SurfaceTypes.ROCK }
        store.stamp(-0.5f, 0f, 0.5f, 0f, 0.1f, 1f, TrailStampKind.WHEEL, 0f, half)
        assertTrue(store.depthAt(-0.3f, 0.025f) > 0f, "sand takes the trail")
        assertEquals(0f, store.depthAt(0.3f, 0.025f), "the trail stops where sand turns to rock")

        val dirt = TrailSurfaceLookup { _, _ -> SurfaceTypes.DIRT }
        assertFalse(store.disc(20f, 20f, kind = TrailStampKind.WHEEL, lookup = dirt), "dirt takes prints only")
        assertTrue(store.disc(20f, 20f, kind = TrailStampKind.FOOT, lookup = dirt))
        for (s in listOf(SurfaceTypes.CONCRETE, SurfaceTypes.ICE, SurfaceTypes.WATER, SurfaceTypes.PARK_CONCRETE)) {
            assertFalse(store.disc(40f, 40f, lookup = { _, _ -> s }), "${s.id} does not deform")
        }
    }

    @Test
    fun Decay_FollowsEachSurfacesRecovery_SandFillsIn_SnowStays() {
        val store = TrailStore()
        store.disc(2.025f, 2.025f)
        store.disc(10.025f, 2.025f, lookup = snow)

        store.decay(300f, TrailDecay.SURFACE, 100)
        assertEquals(SurfaceTypes.SAND.sinkDepth * 0.5f, store.depthAt(2.03f, 2.03f), 2e-4f, "half of sand's 600 s recovery")
        assertEquals(SurfaceTypes.SNOW.sinkDepth, store.depthAt(10.03f, 2.03f), 1e-4f, "snow keeps its tracks")

        store.decay(300.2f, TrailDecay.SURFACE, 100)
        assertEquals(SurfaceTypes.SAND.sinkDepth * 0.5f, store.depthAt(2.03f, 2.03f), 2e-4f, "a tile is revisited after the decay interval only")
        store.decay(700f, TrailDecay.SURFACE, 100)
        assertEquals(0f, store.depthAt(2.03f, 2.03f))
        assertEquals(1, store.tileCount, "the flat sand tile is deleted, the snow one stays")
    }

    @Test
    fun Decay_TheSceneOverride_NeverKeepsEverything_FastClearsEvenSnow() {
        val never = TrailStore().apply { disc(2.025f, 2.025f) }
        never.decay(10_000f, TrailDecay.NEVER, 100)
        assertEquals(SurfaceTypes.SAND.sinkDepth, never.depthAt(2.03f, 2.03f), 1e-4f)

        val fast = TrailStore().apply { disc(2.025f, 2.025f, lookup = snow) }
        fast.decay(TrailStore.FAST_RECOVERY_SECONDS * 0.5f, TrailDecay.FAST, 100)
        assertEquals(SurfaceTypes.SNOW.sinkDepth * 0.5f, fast.depthAt(2.03f, 2.03f), 2e-4f)
        fast.decay(TrailStore.FAST_RECOVERY_SECONDS, TrailDecay.FAST, 100)
        assertEquals(0, fast.tileCount)
    }

    @Test
    fun Decay_IsRoundRobin_AFewTilesPerCall() {
        val store = TrailStore()
        for (i in 0 until 4) store.disc(i * 10f + 1.525f, 2.025f) // one tile each
        assertEquals(2, store.decay(100f, TrailDecay.SURFACE, 2))
        assertEquals(2, store.decay(100f, TrailDecay.SURFACE, 2), "the next call takes the next tiles")
        val depths = (0 until 4).map { store.depthAt(it * 10f + 1.53f, 2.03f) }
        assertTrue(depths.all { it < SurfaceTypes.SAND.sinkDepth - 1e-3f }, "every tile faded once: $depths")
    }

    @Test
    fun MemoryCap_DropsTheLeastRecentlyStampedFarTilesFirst_AndLogsOnce() {
        val reports = ArrayList<String>()
        val store = TrailStore(budgetBytes = 3 * TrailStore.TILE_BYTES, report = { reports += it })
        // A near the focus at the origin but the oldest; B, C, D far; E the last stamp
        store.disc(0.5f, 0.5f, time = 1f)
        store.disc(200.5f, 0.5f, time = 2f)
        store.disc(400.5f, 0.5f, time = 3f)
        store.disc(600.5f, 0.5f, time = 4f)
        store.disc(800.5f, 0.5f, time = 5f)
        val focus = floatArrayOf(0f, 0f)

        assertEquals(2, store.enforceBudget(focus, 1))
        assertTrue(store.depthAt(0.5f, 0.5f) > 0f, "the oldest tile stays: it is near the player")
        assertEquals(0f, store.depthAt(200.5f, 0.5f))
        assertEquals(0f, store.depthAt(400.5f, 0.5f))
        assertTrue(store.depthAt(600.5f, 0.5f) > 0f && store.depthAt(800.5f, 0.5f) > 0f)

        store.disc(1000.5f, 0.5f, time = 6f)
        assertEquals(1, store.enforceBudget(focus, 1))
        assertEquals(0f, store.depthAt(600.5f, 0.5f))
        assertEquals(1, reports.size, "one log line: $reports")
        assertEquals(0, store.enforceBudget(focus, 1), "under the cap nothing drops")
    }

    @Test
    fun MemoryCap_AmongEquallyOldTiles_DropsTheFarthestFirst() {
        val store = TrailStore(budgetBytes = 2 * TrailStore.TILE_BYTES)
        store.disc(300.5f, 0.5f, time = 1f)
        store.disc(900.5f, 0.5f, time = 1f)
        store.disc(0.5f, 0.5f, time = 1f)
        store.enforceBudget(floatArrayOf(0f, 0f), 1)
        assertEquals(0f, store.depthAt(900.5f, 0.5f))
        assertTrue(store.depthAt(300.5f, 0.5f) > 0f)
    }

    @Test
    fun Clear_ForgetsEveryTrail_AndAsksConsumersToRefreshEverything() {
        val store = TrailStore()
        store.disc(2.025f, 2.025f)
        val seen = store.revision
        store.clear()
        assertEquals(0, store.tileCount)
        assertEquals(0f, store.depthAt(2.03f, 2.03f))
        assertFalse(store.changesSince(seen, ArrayList(), ArrayList()), "a consumer from before the clear refreshes everything")
        assertTrue(store.changesSince(store.revision, ArrayList(), ArrayList()))
    }

    @Test
    fun ChangesSince_ListsStampedAndRemovedTiles() {
        val store = TrailStore()
        store.disc(2.025f, 2.025f)
        store.disc(10.025f, 2.025f, lookup = snow)
        val seen = store.revision
        val changed = ArrayList<TrailTile>()
        val removed = ArrayList<Long>()
        assertTrue(store.changesSince(seen, changed, removed))
        assertTrue(changed.isEmpty() && removed.isEmpty())

        store.disc(10.5f, 2.5f, lookup = snow)
        store.decay(TrailStore.FAST_RECOVERY_SECONDS, TrailDecay.FAST, 100)
        assertTrue(store.changesSince(seen, changed, removed))
        assertTrue(changed.isEmpty(), "the snow tile was stamped, then faded away")
        assertEquals(setOf(TrailStore.tileKey(0, 0), TrailStore.tileKey(2, 0)), removed.toSet())
        assertNull(store.tile(0, 0))
        assertNotNull(TrailStore().apply { disc(-0.025f, -0.025f) }.tile(-1, -1), "negative coordinates use floor division")
    }
}
