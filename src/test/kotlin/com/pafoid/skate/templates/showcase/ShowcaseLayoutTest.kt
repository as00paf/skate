package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.templates.blankAssets
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

/**
 * SMP-44: the layout table drives the areas, and the rules of docs/design/SMP-showcase-layout.md are checked against
 * it. Today's layout breaks them; the known violations below shrink as the zone slices (SMP-43 slices 3-6) land, and
 * the last slice empties them.
 */
class ShowcaseLayoutTest {

    /** A footprint: the pad grown by [ShowcaseLayout.PAD_MARGIN]. */
    private class Box(val minX: Float, val maxX: Float, val minZ: Float, val maxZ: Float) {
        fun contains(p: Vector3f) = p.x in minX..maxX && p.z in minZ..maxZ
        fun gapTo(o: Box): Float = maxOf(maxOf(o.minX - maxX, minX - o.maxX), maxOf(o.minZ - maxZ, minZ - o.maxZ))
    }

    private fun footprint(p: ShowcaseLayout.Placement): Box {
        val c = p.center
        val hx = p.halfSize.x + ShowcaseLayout.PAD_MARGIN
        val hz = p.halfSize.z + ShowcaseLayout.PAD_MARGIN
        return Box(c.x - hx, c.x + hx, c.z - hz, c.z + hz)
    }

    @Test
    fun `every area has exactly one placement and reads its centre and pad size from it`() {
        val keys = FeatureShowcase.AREAS.map { it.key }
        assertEquals(keys.sorted(), ShowcaseLayout.PLACEMENTS.map { it.area }.sorted())
        assertEquals(keys.size, keys.toSet().size, "duplicate area keys")
        FeatureShowcase.AREAS.forEach { area ->
            val placement = ShowcaseLayout.placement(area.key)
            assertTrue(placement.zone in ShowcaseLayout.ZONES, "${area.key} zone ${placement.zone.key}")
            assertEquals(Vector3f(placement.zone.origin).add(placement.offset), area.center, area.key)
            assertEquals(placement.halfSize, area.size, area.key)
            assertEquals(0f, area.center.y, area.key)
            assertTrue(area.size.x > 0f && area.size.z > 0f, "${area.key} pad ${area.size}")
        }
    }

    @Test
    fun `moving a zone origin moves its areas with it`() {
        val zone = ShowcaseLayout.Zone("test", Vector3f(100f, 0f, -50f))
        val placement = ShowcaseLayout.Placement("x", zone, Vector3f(2f, 0f, 3f), Vector3f(1f, 0f, 1f))
        assertEquals(Vector3f(102f, 0f, -47f), placement.center)
        zone.origin.set(0f, 0f, 0f)
        assertEquals(Vector3f(2f, 0f, 3f), placement.center)
    }

    @Test
    fun `the pad of each area is drawn where the table puts it`() {
        val scene = showcase()
        FeatureShowcase.AREAS.forEach { area ->
            val group = scene.children.single { it.name == FeatureShowcase.areaName(area) }
            val pad = group.children.first().getComponent<Transform>()!!
            assertEquals(ShowcaseLayout.center(area.key).x, pad.translation.x, 1e-4f, area.key)
            assertEquals(ShowcaseLayout.center(area.key).z, pad.translation.z, 1e-4f, area.key)
        }
    }

    @Test
    fun `no two footprints come closer than the clearance, apart from the known clashes`() {
        val placements = ShowcaseLayout.PLACEMENTS
        val clashes = placements.flatMapIndexed { i, a ->
            placements.drop(i + 1).filter { b -> footprint(a).gapTo(footprint(b)) < ShowcaseLayout.CLEARANCE }
                .map { b -> pair(a.area, b.area) }
        }.toSet()
        val known = KNOWN_CLASHES.flatMap { (a, bs) -> bs.map { pair(a, it) } }.toSet()
        assertEquals(emptyList<String>(), (clashes - known).sorted(), "new clashes: move the area in ShowcaseLayout")
        assertEquals(emptyList<String>(), (known - clashes).sorted(), "fixed clashes: remove them from KNOWN_CLASHES")
    }

    @Test
    fun `every object of an area stands inside its footprint, apart from the known spills`() {
        val scene = showcase()
        val spills = FeatureShowcase.AREAS.associate { area ->
            val box = footprint(ShowcaseLayout.placement(area.key))
            val group = scene.children.single { it.name == FeatureShowcase.areaName(area) }
            area.key to group.children
                .filter { it.getComponent<UICanvasComponent>() == null }
                .mapNotNull { go -> go.getComponent<Transform>()?.let { go.name to it.translation } }
                .filterNot { (_, at) -> box.contains(at) }
                .map { it.first }
        }.filterValues { it.isNotEmpty() }
        val unexpected = spills.filterKeys { it !in KNOWN_SPILLS }
        assertEquals(emptyMap<String, List<String>>(), unexpected, "objects outside their area's footprint")
        assertEquals(emptyList<String>(), (KNOWN_SPILLS - spills.keys).sorted(), "fixed spills: remove them from KNOWN_SPILLS")
    }

    @Test
    fun `footprint gap is the distance between the nearest edges`() {
        val a = Box(0f, 2f, 0f, 2f)
        assertEquals(3f, a.gapTo(Box(5f, 6f, 0f, 2f)))
        assertEquals(1f, a.gapTo(Box(3f, 4f, -1f, 3f)))
        assertTrue(a.gapTo(Box(1f, 3f, 1f, 3f)) < 0f, "overlap")
        assertTrue(a.contains(Vector3f(2f, 9f, 0f)))
        assertTrue(!a.contains(Vector3f(2.1f, 0f, 0f)))
    }

    private fun pair(a: String, b: String) = if (a < b) "$a/$b" else "$b/$a"

    private fun showcase(): Scene {
        val assets = blankAssets()
        val engine = mockk<Engine>(relaxed = true).also { every { it.assetsManager } returns assets }
        val prefabs = PrefabsGenerator(engine).apply { projectAssetsDir = "P\\Assets\\" }
        return FeatureShowcase.populate(Scene(FeatureShowcase.SCENE_NAME), prefabs)
    }

    private companion object {
        /** Today's clashes under the design's 6 m clearance (SMP-43); each zone slice deletes its lines. */
        val KNOWN_CLASHES = mapOf(
            "lights" to setOf("shadows", "physics", "joints", "nature", "achievements", "quests", "coop", "weapons"),
            "shadows" to setOf(
                "materials", "physics", "joints", "vehicle", "nature", "terrain", "city", "achievements", "quests",
                "coop", "currency", "online", "weapons",
            ),
            "materials" to setOf(
                "particles", "joints", "vehicle", "audio", "terrain", "items", "city", "coop", "currency", "online",
                "stats", "ratios", "weapons",
            ),
            "particles" to setOf(
                "vehicle", "audio", "terrain", "items", "postfx", "online", "stats", "ratios", "weapons",
            ),
            "physics" to setOf("joints", "prefabs", "weapons"),
            "joints" to setOf("vehicle", "prefabs", "netcode", "weapons"),
            "vehicle" to setOf("audio", "prefabs", "netcode", "animation", "fog", "weapons"),
            "audio" to setOf("netcode", "animation", "fog", "weapons"),
            "prefabs" to setOf("netcode", "surfaces", "swim"),
            "netcode" to setOf("animation", "surfaces"),
            "animation" to setOf("fog", "surfaces", "destruction", "ai"),
            "fog" to setOf("surfaces", "destruction", "ai"),
            "nature" to setOf("terrain", "city", "achievements", "quests", "coop", "currency"),
            "terrain" to setOf("items", "city", "coop", "currency", "online", "stats", "ratios"),
            "items" to setOf("postfx", "online", "stats", "ratios"),
            "postfx" to setOf("stats", "ratios"),
            "city" to setOf("quests", "coop", "currency", "online"),
            "surfaces" to setOf("destruction", "swim", "ai"),
            "destruction" to setOf("ai"),
            "achievements" to setOf("quests"),
            "quests" to setOf("coop"),
            "coop" to setOf("currency", "online"),
            "currency" to setOf("online"),
            "online" to setOf("stats", "ratios"),
            "stats" to setOf("ratios"),
        )

        /**
         * Areas with an object whose origin is outside their pad + margin today (the City's content is the generated
         * city, 300 m away); SMP-43 slice 2 records real footprints, bounding boxes included.
         */
        val KNOWN_SPILLS = setOf("animation", "fog", "terrain", "items", "city", "surfaces", "swim")
    }
}
