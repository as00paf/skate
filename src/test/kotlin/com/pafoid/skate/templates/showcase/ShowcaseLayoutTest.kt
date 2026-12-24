package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.net.LoopbackPredictionComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.templates.blankAssets
import com.pafoid.skate.templates.showcase.ShowcaseLayout.Footprint
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ShowcaseLayoutTest {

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
        val zone = ShowcaseLayout.Zone("test", Vector3f(100f, 0f, -50f), Vector4f(1f))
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
            val pad = group.children.first().transform()
            assertEquals(ShowcaseLayout.center(area.key).x, pad.translation.x, 1e-4f, area.key)
            assertEquals(ShowcaseLayout.center(area.key).z, pad.translation.z, 1e-4f, area.key)
        }
    }

    @Test
    fun `no two pads come closer than the clearance`() {
        val placements = ShowcaseLayout.PLACEMENTS
        val clashes = placements.flatMapIndexed { i, a ->
            placements.drop(i + 1)
                .filter { b -> a.padFootprint.gapTo(b.padFootprint) < ShowcaseLayout.FOOTPRINT_CLEARANCE }
                .map { b -> pair(a.area, b.area) }
        }
        assertEquals(emptyList<String>(), clashes.sorted(), "clashes: move the area in ShowcaseLayout")
    }

    @Test
    fun `every object of an area stands inside its footprint, apart from the known spills`() {
        val scene = showcase()
        val spills = FeatureShowcase.AREAS.flatMap { area ->
            val box = ShowcaseLayout.footprint(area.key)
            val group = scene.children.single { it.name == FeatureShowcase.areaName(area) }
            group.children
                .filter { it.getComponent<UICanvasComponent>() == null }
                .mapNotNull { go -> go.getComponent<Transform>()?.let { go.name to it.translation } }
                .filterNot { (_, at) -> box.contains(at) }
                .map { "${area.key}: ${it.first}" }
        }.toSet()
        assertEquals(emptyList<String>(), (spills - KNOWN_SPILLS).sorted(), "objects outside their area's footprint")
        val fixed = (KNOWN_SPILLS - spills).sorted()
        assertEquals(emptyList<String>(), fixed, "fixed spills: remove them from KNOWN_SPILLS")
    }

    @Test
    fun `footprint gap is the distance between the nearest edges`() {
        val a = Footprint(0f, 2f, 0f, 2f)
        assertEquals(3f, a.gapTo(Footprint(5f, 6f, 0f, 2f)))
        assertEquals(1f, a.gapTo(Footprint(3f, 4f, -1f, 3f)))
        assertTrue(a.gapTo(Footprint(1f, 3f, 1f, 3f)) < 0f, "overlap")
        assertTrue(a.contains(Vector3f(2f, 9f, 0f)))
        assertTrue(!a.contains(Vector3f(2.1f, 0f, 0f)))
    }

    @Test
    fun `an area without a declared footprint reaches one margin past its pad, a declared one moves with its centre`() {
        val zone = ShowcaseLayout.Zone("test", Vector3f(10f, 0f, 20f), Vector4f(1f))
        val pad = ShowcaseLayout.Placement("pad", zone, Vector3f(), Vector3f(3f, 0f, 2f)).footprint
        assertEquals(listOf(6f, 14f, 17f, 23f), bounds(pad))
        val declared = ShowcaseLayout.Placement(
            "x", zone, Vector3f(1f, 0f, 0f), Vector3f(1f, 0f, 1f), Footprint(-2f, 8f, -30f, 3f),
        )
        assertEquals(listOf(9f, 19f, -10f, 23f), bounds(declared.footprint))
        assertEquals(listOf(9f, 13f, 18f, 22f), bounds(declared.padFootprint))
    }

    @Test
    fun `every footprint covers its pad`() {
        ShowcaseLayout.PLACEMENTS.forEach { p ->
            val pad = p.padFootprint
            val fp = p.footprint
            assertTrue(fp.minX <= pad.minX && fp.maxX >= pad.maxX && fp.minZ <= pad.minZ && fp.maxZ >= pad.maxZ, p.area)
        }
    }

    @Test
    fun `the systems zone holds its nine areas, each pad clear of every other pad`() {
        val systems = ShowcaseLayout.placements(ShowcaseLayout.SYSTEMS)
        assertEquals(SYSTEMS_AREAS, systems.map { it.area }.toSet())
        ShowcaseLayout.PLACEMENTS.filterNot { it.area == "audio" }.forEach { other ->
            systems.filter { it !== other }.forEach { p ->
                val gap = p.padFootprint.gapTo(other.padFootprint)
                assertTrue(gap >= ShowcaseLayout.FOOTPRINT_CLEARANCE, "${p.area}/${other.area} gap $gap")
            }
        }
    }

    @Test
    fun `the characters zone holds its four areas, each footprint clear of every other footprint`() {
        val characters = ShowcaseLayout.placements(ShowcaseLayout.CHARACTERS)
        assertEquals(CHARACTERS_AREAS, characters.map { it.area }.toSet())
        ShowcaseLayout.PLACEMENTS.forEach { other ->
            characters.filter { it !== other }.forEach { p ->
                val gap = p.footprint.gapTo(other.footprint)
                assertTrue(gap >= ShowcaseLayout.FOOTPRINT_CLEARANCE, "${p.area}/${other.area} gap $gap")
            }
        }
    }

    @Test
    fun `the rendering and physics zones hold their areas, each footprint clear of every other footprint`() {
        val zones = listOf(ShowcaseLayout.RENDERING to RENDERING_AREAS, ShowcaseLayout.PHYSICS to PHYSICS_AREAS)
        zones.forEach { (zone, keys) ->
            val inZone = ShowcaseLayout.placements(zone)
            assertEquals(keys, inZone.map { it.area }.toSet(), zone.key)
            ShowcaseLayout.PLACEMENTS.forEach { other ->
                inZone.filter { it !== other }.forEach { p ->
                    val gap = p.footprint.gapTo(other.footprint)
                    assertTrue(gap >= ShowcaseLayout.FOOTPRINT_CLEARANCE, "${p.area}/${other.area} gap $gap")
                }
            }
        }
    }

    @Test
    fun `the rendering and physics floors meet the grey floor's near edge and each other, a street from every pad`() {
        val near = FeatureShowcase.FLOOR_CENTER.z + FeatureShowcase.FLOOR_HALF.z
        assertEquals(near, ShowcaseLayout.LEGACY_FLOOR_NEAR_EDGE)
        val rendering = zoneFloor(ShowcaseLayout.RENDERING)
        val physics = zoneFloor(ShowcaseLayout.PHYSICS)
        assertEquals(near, rendering.minZ)
        assertEquals(near, physics.minZ)
        assertEquals(ShowcaseLayout.RENDERING_FLOOR_EAST_EDGE, rendering.maxX)
        assertEquals(ShowcaseLayout.RENDERING_FLOOR_EAST_EDGE, physics.minX)
        val scene = showcase()
        listOf(ShowcaseLayout.RENDERING to rendering, ShowcaseLayout.PHYSICS to physics).forEach { (zone, floor) ->
            ShowcaseLayout.placements(zone).forEach { p ->
                assertTrue(covers(floor, p.footprint), "${zone.key}: ${p.area}")
                val street = p.footprint.minZ - near
                assertTrue(street >= STREET, "${p.area} $street m from the grey floor")
            }
            FeatureShowcase.ZONE_FLOORS.filter { it.first !== zone }.forEach { (other, box) ->
                assertTrue(floor.gapTo(box) >= 0f, "${zone.key} floor overlaps ${other.key}")
            }
            val t = scene.children.single { it.name == FeatureShowcase.zoneFloorName(zone) }.transform()
            assertEquals(floor.centerX, t.translation.x, 1e-4f, zone.key)
            assertEquals(floor.centerZ, t.translation.z, 1e-4f, zone.key)
            assertEquals((floor.maxX - floor.minX) / 2f, t.scale.x, 1e-4f, zone.key)
            assertEquals((floor.maxZ - floor.minZ) / 2f, t.scale.z, 1e-4f, zone.key)
        }
        val renderingPads = ShowcaseLayout.placements(ShowcaseLayout.RENDERING).maxOf { it.footprint.maxX }
        val physicsPads = ShowcaseLayout.placements(ShowcaseLayout.PHYSICS).minOf { it.footprint.minX }
        assertTrue(physicsPads - renderingPads >= STREET, "street between the zones ${physicsPads - renderingPads} m")
    }

    @Test
    fun `the fog posts run back from the tower inside the fog footprint`() {
        val scene = showcase()
        val tower = scene.named("[Fog] Tower").transform().translation
        val fog = ShowcaseLayout.footprint("fog")
        val posts = (0 until FOG_POSTS).map { scene.named("[Fog] Post_$it").transform().translation }
        posts.forEach { assertTrue(fog.contains(it), "post $it outside ${bounds(fog)}") }
        posts.zipWithNext().forEach { (a, b) -> assertTrue(b.z < a.z, "the posts recede from the camera") }
        assertTrue(posts.last().z < tower.z - FOG_DEPTH, "the last post stands ${tower.z - posts.last().z} m behind")
    }

    @Test
    fun `the AI area lies east of the animation area, out of its enemies' sight from the Walker's spot`() {
        val animation = ShowcaseLayout.footprint("animation")
        val ai = ShowcaseLayout.placement("ai")
        assertTrue(ai.footprint.minX > animation.maxX, "AI ${bounds(ai.footprint)} east of ${bounds(animation)}")
        assertTrue(ai.center.z in animation.minZ..animation.maxZ, "AI on the animation row")
        val scene = showcase()
        val walker = scene.named(FeatureShowcase.WALKER).transform().translation
        val sight = maxOf(FeatureShowcase.AI_GUARD_SIGHT, FeatureShowcase.AI_RUSHER_SIGHT)
        listOf(FeatureShowcase.AI_GUARD, FeatureShowcase.AI_RUSHER).forEach { name ->
            val at = scene.named(name).transform().translation
            assertTrue(at.distance(walker) > sight, "$name sees the Walker's spot")
        }
    }

    @Test
    fun `the weapons lane runs along the characters zone's far edge, its backstop facing open floor`() {
        val weapons = ShowcaseLayout.footprint("weapons")
        val floor = zoneFloor(ShowcaseLayout.CHARACTERS)
        assertEquals(floor.minZ, weapons.minZ - ShowcaseLayout.ZONE_FLOOR_MARGIN, 1e-4f)
        ShowcaseLayout.placements(ShowcaseLayout.CHARACTERS).filter { it.area != "weapons" }.forEach { p ->
            assertTrue(p.footprint.minZ > weapons.maxZ, "${p.area} north of the lane")
        }
    }

    @Test
    fun `the characters floor covers its pads, meets the legacy floor's left edge, stays off the island and pool`() {
        val legacyLeftEdge = FeatureShowcase.FLOOR_CENTER.x - FeatureShowcase.FLOOR_HALF.x
        assertEquals(legacyLeftEdge, ShowcaseLayout.LEGACY_FLOOR_LEFT_EDGE)
        val floor = zoneFloor(ShowcaseLayout.CHARACTERS)
        assertEquals(ShowcaseLayout.LEGACY_FLOOR_LEFT_EDGE, floor.maxX)
        assertTrue(floor.minZ >= FeatureShowcase.FLOOR_FAR_EDGE, "floor $floor reaches past the legacy far edge")
        ShowcaseLayout.placements(ShowcaseLayout.CHARACTERS).forEach { p ->
            assertTrue(covers(floor, p.footprint), p.area)
        }
        assertTrue(floor.gapTo(ShowcaseLayout.footprint("swim")) > 0f, "floor $floor meets the swim basin")
        val island = FeatureShowcase.ISLAND_CENTER
        val half = FeatureShowcase.ISLAND_HALF_SIZE
        val islandBox = Footprint(island.x - half, island.x + half, island.z - half, island.z + half)
        assertTrue(floor.gapTo(islandBox) > 0f, "floor $floor meets the island")
        val scene = showcase()
        val box = scene.children.single { it.name == FeatureShowcase.zoneFloorName(ShowcaseLayout.CHARACTERS) }
        val t = box.transform()
        assertEquals(floor.centerX, t.translation.x, 1e-4f)
        assertEquals(floor.centerZ, t.translation.z, 1e-4f)
        assertEquals((floor.maxZ - floor.minZ) / 2f, t.scale.z, 1e-4f)
    }

    @Test
    fun `the audio area's puddle slot holds the surface zone demo, clear of every other pad`() {
        val audio = ShowcaseLayout.placement("audio")
        val slot = ShowcaseLayout.AUDIO_PUDDLE_SLOT.movedBy(audio.center)
        val fp = audio.footprint
        assertTrue(covers(fp, slot), "slot outside audio")
        assertTrue(slot.gapTo(audio.padFootprint) >= 0f, "slot overlaps the audio pad")
        ShowcaseLayout.PLACEMENTS.filter { it !== audio }.forEach { p ->
            val gap = slot.gapTo(p.padFootprint)
            assertTrue(gap >= ShowcaseLayout.FOOTPRINT_CLEARANCE, "${p.area} is $gap m from the puddle slot")
        }
        val scene = showcase()
        val group = scene.children.single { it.name == "[Audio] Area" }
        val inSlot = group.children.filter { it.getComponent<Transform>()?.translation?.let(slot::contains) == true }
        val zones = listOf(FeatureShowcase.GLASS_ZONE, FeatureShowcase.PUDDLE_ZONE, FeatureShowcase.GRAVEL_ZONE)
        val demo = listOf(FeatureShowcase.ASPHALT_STRIP) + zones + zones.map { "$it decal" }
        assertEquals(demo.sorted(), inSlot.map { it.name }.sorted(), "the puddle slot holds AUD-34's strip and zones")
        inSlot.forEach { child ->
            val t = child.transform()
            val extent = Footprint(
                t.translation.x - t.scale.x, t.translation.x + t.scale.x,
                t.translation.z - t.scale.z, t.translation.z + t.scale.z,
            )
            assertTrue(covers(slot, extent), "${child.name} ${bounds(extent)} reaches past the slot ${bounds(slot)}")
        }
    }

    @Test
    fun `the systems floor covers its pads and meets the legacy floor's right edge`() {
        assertEquals(FeatureShowcase.FLOOR_RIGHT_EDGE, ShowcaseLayout.LEGACY_FLOOR_RIGHT_EDGE)
        val floor = zoneFloor(ShowcaseLayout.SYSTEMS)
        assertEquals(FeatureShowcase.FLOOR_RIGHT_EDGE, floor.minX)
        assertTrue(floor.minZ >= FeatureShowcase.FLOOR_FAR_EDGE, "floor $floor reaches past the legacy far edge")
        ShowcaseLayout.placements(ShowcaseLayout.SYSTEMS).forEach { p ->
            val fp = p.footprint
            assertTrue(covers(floor, fp), p.area)
        }
        val scene = showcase()
        val floorName = FeatureShowcase.zoneFloorName(ShowcaseLayout.SYSTEMS)
        val box = scene.children.single { it.name == floorName }.transform()
        assertEquals(floor.centerX, box.translation.x, 1e-4f)
        assertEquals(floor.centerZ, box.translation.z, 1e-4f)
        assertEquals((floor.maxX - floor.minX) / 2f, box.scale.x, 1e-4f)
        assertEquals(FeatureShowcase.FLOOR_CENTER.y, box.translation.y, 1e-4f)
    }

    @Test
    fun `each zone has one floor box named after it, in its own colour, and the world's is the legacy floor`() {
        val scene = showcase()
        val floors = scene.children.filter { it.name.startsWith("Floor") }
        assertEquals(ShowcaseLayout.ZONES.map(FeatureShowcase::zoneFloorName).toSet(), floors.map { it.name }.toSet())
        assertEquals(ShowcaseLayout.ZONES.size, floors.size)
        ShowcaseLayout.ZONES.forEach { zone ->
            val floor = floors.single { it.name == FeatureShowcase.zoneFloorName(zone) }
            val render = requireNotNull(floor.getComponent<RenderComponent>()) { "${floor.name} is not drawn" }
            assertEquals(zone.color, render.material?.baseColor, zone.key)
        }
        assertEquals(ShowcaseLayout.ZONES.size, ShowcaseLayout.ZONES.map { it.color }.toSet().size)
        val c = FeatureShowcase.FLOOR_CENTER
        val h = FeatureShowcase.FLOOR_HALF
        assertEquals(listOf(c.x - h.x, c.x + h.x, c.z - h.z, c.z + h.z), bounds(zoneFloor(ShowcaseLayout.WORLD)))
    }

    @Test
    fun `a zone's extent holds its floor and every footprint of its areas`() {
        ShowcaseLayout.ZONES.forEach { zone ->
            val extent = ShowcaseLayout.extent(zone)
            assertTrue(covers(extent, zoneFloor(zone)), zone.key)
            ShowcaseLayout.placements(zone).forEach { assertTrue(covers(extent, it.footprint), it.area) }
        }
    }

    @Test
    fun `the world zone holds its five areas on the grey floor, each footprint clear of every other footprint`() {
        val world = ShowcaseLayout.placements(ShowcaseLayout.WORLD)
        assertEquals(WORLD_AREAS, world.map { it.area }.toSet())
        ShowcaseLayout.PLACEMENTS.forEach { other ->
            world.filter { it !== other }.forEach { p ->
                val gap = p.footprint.gapTo(other.footprint)
                assertTrue(gap >= ShowcaseLayout.FOOTPRINT_CLEARANCE, "${p.area}/${other.area} gap $gap")
            }
        }
        val grey = Footprint(
            ShowcaseLayout.LEGACY_FLOOR_LEFT_EDGE, ShowcaseLayout.LEGACY_FLOOR_RIGHT_EDGE,
            FeatureShowcase.FLOOR_FAR_EDGE, ShowcaseLayout.LEGACY_FLOOR_NEAR_EDGE,
        )
        world.forEach { p ->
            val c = p.center
            val pad = Footprint(c.x - p.halfSize.x, c.x + p.halfSize.x, c.z - p.halfSize.z, c.z + p.halfSize.z)
            assertTrue(covers(grey, pad), "${p.area} pad ${bounds(pad)} off the floor")
        }
        world.filter { it.area != "swim" }.forEach { p -> assertTrue(covers(grey, p.footprint), p.area) }
    }

    @Test
    fun `the city pad stands at the grey floor's far edge nearest causeway east, with a clear walk to it`() {
        val scene = showcase()
        val causeway = scene.named(FeatureShowcase.CITY_CAUSEWAY_EAST).transform()
        val start = Vector3f(causeway.translation.x - causeway.scale.x, 0f, causeway.translation.z)
        val city = ShowcaseLayout.placement("city")
        val nearest = ShowcaseLayout.placements(ShowcaseLayout.WORLD).minBy { it.center.distance(start) }
        assertEquals("city", nearest.area)
        val far = FeatureShowcase.FLOOR_FAR_EDGE
        assertTrue(city.padFootprint.minZ - far <= ShowcaseLayout.ZONE_FLOOR_MARGIN, "pad ${bounds(city.padFootprint)}")
        val walk = Footprint(city.center.x, start.x, far, city.center.z)
        ShowcaseLayout.PLACEMENTS.filter { it !== city }.forEach { p ->
            assertTrue(walk.gapTo(p.footprint) > 0f, "${p.area} stands between the city pad and the causeway")
        }
    }

    @Test
    fun `the netcode demo runs while the camera cycle shows the Ratios station`() {
        val scene = showcase()
        val session = scene.named("[Netcode] Session")
        val radius = requireNotNull(session.getComponent<LoopbackPredictionComponent>()) { "no session" }.activeRadius
        val camera = scene.named(FeatureShowcase.RATIOS_CAMERA).transform().translation
        assertTrue(FeatureShowcase.RATIOS_CAMERA in FeatureShowcase.CAMERA_CYCLE_CAMERAS)
        val distance = camera.distance(session.transform().translation)
        assertTrue(distance <= radius, "Ratios camera $distance m from the netcode session, radius $radius")
    }

    @Test
    fun `the systems zone stays off the city causeways`() {
        val floor = zoneFloor(ShowcaseLayout.SYSTEMS)
        val scene = showcase()
        listOf(FeatureShowcase.CITY_CAUSEWAY_EAST, FeatureShowcase.CITY_CAUSEWAY_NORTH).forEach { name ->
            val t = scene.named(name).transform()
            val at = t.translation
            val road = Footprint(at.x - t.scale.x, at.x + t.scale.x, at.z - t.scale.z, at.z + t.scale.z)
            assertTrue(floor.gapTo(road) > 0f, "$name $road meets the systems floor $floor")
        }
    }

    private fun Scene.named(name: String): GameObject =
        requireNotNull(findFirstByName(name)) { "no '$name' in the showcase" }

    private fun GameObject.transform(): Transform =
        requireNotNull(getComponent<Transform>()) { "$name has no Transform" }

    private fun zoneFloor(zone: ShowcaseLayout.Zone): Footprint = ShowcaseLayout.floor(zone)

    private fun bounds(f: Footprint) = listOf(f.minX, f.maxX, f.minZ, f.maxZ)

    private fun covers(outer: Footprint, inner: Footprint) =
        outer.minX <= inner.minX && outer.maxX >= inner.maxX && outer.minZ <= inner.minZ && outer.maxZ >= inner.maxZ

    private fun pair(a: String, b: String) = if (a < b) "$a/$b" else "$b/$a"

    private fun showcase(): Scene {
        val assets = blankAssets()
        val engine = mockk<Engine>(relaxed = true).also { every { it.assetsManager } returns assets }
        val prefabs = PrefabsGenerator(engine).apply { projectAssetsDir = "P\\Assets\\" }
        return FeatureShowcase.populate(Scene(FeatureShowcase.SCENE_NAME), prefabs)
    }

    private companion object {
        const val STREET = 10f
        const val FOG_POSTS = 8
        const val FOG_DEPTH = 30f

        val CHARACTERS_AREAS = setOf("animation", "ai", "prefabs", "weapons")

        val SYSTEMS_AREAS = setOf(
            "coop", "quests", "achievements", "currency", "stats", "online", "ratios", "netcode", "audio",
        )

        val RENDERING_AREAS = setOf("lights", "shadows", "materials", "particles", "fog", "postfx", "worldtext")

        val PHYSICS_AREAS = setOf("physics", "joints", "vehicle", "destruction", "surfaces")

        val WORLD_AREAS = setOf("nature", "terrain", "items", "city", "swim")

        val KNOWN_SPILLS = setOf(
            "terrain: [Terrain] Island",
            "terrain: [Terrain] Sea",
            "terrain: [Terrain] Island Ramp",
            "city: [City] Causeway East",
            "city: [City] Causeway North",
            "city: [City] Outskirts",
            "items: ${FeatureShowcase.SPARRING_CRATE}",
        )
    }
}
