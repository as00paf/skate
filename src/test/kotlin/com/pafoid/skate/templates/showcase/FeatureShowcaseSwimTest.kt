package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.gameplay.WaterResponse
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.UIButtonComponent
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.util.Properties

class FeatureShowcaseSwimTest {
    private val assets = mockk<AssetsManager>(relaxed = true).also {
        every { it.loadModel(any()) } returns `3dModel`(mesh = listOf(), skeleton = Skeleton(Bone(0, "root"), 1))
        every { it.loadAnimationSync(any()) } returns Animation("idle", emptyList(), 1f, "idle.fbx")
        every { it.getTexture(any()) } returns Texture()
    }
    private val engine = mockk<Engine>(relaxed = true).also { every { it.assetsManager } returns assets }
    private val scene = FeatureShowcase.populate(Scene(FeatureShowcase.SCENE_NAME), PrefabsGenerator(engine).apply { projectAssetsDir = "P\\Assets\\" })
        .also { TransformSystem().apply { init(it) }.update(0f) }

    private fun obj(name: String): GameObject = scene.findFirstByName(name) ?: error("no $name")
    private val floorTop = FeatureShowcase.FLOOR_CENTER.y + FeatureShowcase.FLOOR_HALF.y

    /** World bounds (min, max) of a static unit-cube box. */
    private fun bounds(go: GameObject): Pair<Vector3f, Vector3f> {
        assertNotNull(go.getComponent<BoxCollider3D>(), "${go.name} is solid")
        val m = go.getComponent<Transform>()!!.worldMatrix
        val corners = (0 until 8).map { i -> m.transformPosition(Vector3f(if (i and 1 == 0) -1f else 1f, if (i and 2 == 0) -1f else 1f, if (i and 4 == 0) -1f else 1f)) }
        return Vector3f(corners.minOf { it.x }, corners.minOf { it.y }, corners.minOf { it.z }) to
            Vector3f(corners.maxOf { it.x }, corners.maxOf { it.y }, corners.maxOf { it.z })
    }

    private val water get() = obj(FeatureShowcase.SWIM_WATER)
    private val skater get() = obj(FeatureShowcase.SURFACES_SKATER)

    @Test
    fun `the basin is 3 m deep or more, off the floor, beside the Swim pad`() {
        val w = water.getComponent<WaterComponent>()!!
        assertTrue(w.depth >= 3f, "depth ${w.depth}")
        assertEquals(FeatureShowcase.SWIM_DEPTH, w.depth)
        val surface = water.getComponent<Transform>()!!.translation
        assertEquals(floorTop - FeatureShowcase.SWIM_FREEBOARD, surface.y, 1e-5f, "the surface is just under the floor's top")
        assertEquals(FeatureShowcase.SWIM_MAX_X - FeatureShowcase.SWIM_MIN_X, w.sizeX)
        assertEquals(FeatureShowcase.SWIM_MAX_Z - FeatureShowcase.SWIM_MIN_Z, w.sizeZ)
        assertEquals((FeatureShowcase.SWIM_MIN_X + FeatureShowcase.SWIM_MAX_X) / 2f, surface.x)
        assertTrue(w.cutsOcean, "the showcase sea does not show through the basin")
        assertEquals(FeatureShowcase.FLOOR_CENTER.x - FeatureShowcase.FLOOR_HALF.x, FeatureShowcase.SWIM_MAX_X, "the basin starts at the floor's west edge")

        val (floorMin, floorMax) = bounds(obj(FeatureShowcase.SWIM_FLOOR))
        assertEquals(surface.y - w.depth, floorMax.y, 1e-4f, "the basin's floor is the water's depth down")
        assertTrue(floorMin.x <= FeatureShowcase.SWIM_MIN_X && floorMax.x >= FeatureShowcase.SWIM_MAX_X &&
            floorMin.z <= FeatureShowcase.SWIM_MIN_Z && floorMax.z >= FeatureShowcase.SWIM_MAX_Z, "the floor covers the basin")
        val (westMin, westMax) = bounds(obj("[Swim] West wall"))
        assertEquals(FeatureShowcase.SWIM_MIN_X, westMax.x, 1e-4f)
        val (northMin, northMax) = bounds(obj("[Swim] North wall"))
        val (southMin, southMax) = bounds(obj("[Swim] South wall"))
        assertEquals(FeatureShowcase.SWIM_MIN_Z, northMax.z, 1e-4f)
        assertEquals(FeatureShowcase.SWIM_MAX_Z, southMin.z, 1e-4f)
        listOf(westMin to westMax, northMin to northMax, southMin to southMax).forEach { (lo, hi) ->
            assertEquals(floorTop, hi.y, 1e-4f, "walls are flush with the floor's top")
            assertTrue(lo.y <= floorMax.y, "walls reach the basin's floor")
        }
        assertTrue(northMax.x <= FeatureShowcase.SWIM_MAX_X + 1e-4f && southMax.x <= FeatureShowcase.SWIM_MAX_X + 1e-4f,
            "the side walls stop at the floor's edge (no coplanar tops)")

        val pad = FeatureShowcase.AREAS.single { it.key == "swim" }
        assertTrue(pad.center.x - pad.size.x > FeatureShowcase.SWIM_MAX_X, "the Swim pad is on the floor, not over the water")
        assertTrue(pad.center.z - pad.size.z <= FeatureShowcase.SWIM_MAX_Z && pad.center.z + pad.size.z >= FeatureShowcase.SWIM_MIN_Z, "the pad is beside the basin")
        val surfaces = FeatureShowcase.AREAS.single { it.key == "surfaces" }
        assertTrue(pad.center.x + pad.size.x < surfaces.center.x - surfaces.size.x, "the Swim pad does not overlap Surfaces")
    }

    @Test
    fun `the floor's edge along the deep part is a climb-out edge for the treading skater`() {
        val swim = skater.getComponent<SwimComponent>()!!
        val surface = water.getComponent<Transform>()!!.translation.y
        // Treading, the head is surfaceHeadHeight above the water and the feet bodyHeight below the head.
        val feet = surface + swim.surfaceHeadHeight - swim.bodyHeight
        val edge = floorTop - feet
        assertTrue(edge in swim.climbOutMinHeight..swim.climbOutMaxHeight,
            "the edge is $edge m above the feet; climb-out takes ${swim.climbOutMinHeight}..${swim.climbOutMaxHeight}")
        val (lo, hi) = bounds(obj(FeatureShowcase.SWIM_EDGE_WALL))
        assertEquals(FeatureShowcase.SWIM_MAX_X, lo.x, 1e-4f, "the edge face is the floor's edge")
        assertEquals(FeatureShowcase.FLOOR_CENTER.y - FeatureShowcase.FLOOR_HALF.y, hi.y, 1e-4f, "it meets the floor's bottom")
        assertTrue(lo.y <= surface - FeatureShowcase.SWIM_DEPTH, "it reaches the basin's floor")
        assertTrue(lo.z <= FeatureShowcase.SWIM_EDGE_Z_MIN && hi.z >= FeatureShowcase.SWIM_SLOPE_Z_MIN, "along the whole deep part")
        assertTrue(FeatureShowcase.SWIM_SLOPE_Z_MIN - FeatureShowcase.SWIM_EDGE_Z_MIN >= 5f, "the deep part is long enough to swim along")
    }

    @Test
    fun `the slope rises from the basin's floor to the floor's top, walkable to wade out`() {
        val slope = obj(FeatureShowcase.SWIM_SLOPE)
        val m = slope.getComponent<Transform>()!!.worldMatrix
        val low = m.transformPosition(Vector3f(-1f, 1f, 0f))
        val high = m.transformPosition(Vector3f(1f, 1f, 0f))
        val bottom = water.getComponent<Transform>()!!.translation.y - FeatureShowcase.SWIM_DEPTH
        assertEquals(FeatureShowcase.SWIM_MIN_X, low.x, 0.01f); assertEquals(bottom, low.y, 0.01f)
        assertEquals(FeatureShowcase.SWIM_MAX_X, high.x, 0.01f); assertEquals(floorTop, high.y, 0.01f)
        val (lo, hi) = bounds(slope)
        assertEquals(FeatureShowcase.SWIM_SLOPE_Z_MIN, lo.z, 1e-4f); assertEquals(FeatureShowcase.SWIM_MAX_Z, hi.z, 1e-4f)
        val maxSlope = skater.getComponent<CharacterBody3D>()?.maxSlopeAngle ?: CharacterBody3D().maxSlopeAngle
        assertTrue(FeatureShowcase.SWIM_SLOPE_DEG < maxSlope - 10f, "slope ${FeatureShowcase.SWIM_SLOPE_DEG}° vs walkable $maxSlope°")
    }

    @Test
    fun `a deck flush with the floor closes round the basin's walls up to the floor's near edge`() {
        val (north, northHi) = bounds(obj(FeatureShowcase.SWIM_DECK_NORTH))
        val (west, westHi) = bounds(obj(FeatureShowcase.SWIM_DECK_WEST))
        val (south, southHi) = bounds(obj(FeatureShowcase.SWIM_DECK_SOUTH))
        val floorBottom = FeatureShowcase.FLOOR_CENTER.y - FeatureShowcase.FLOOR_HALF.y
        listOf(north to northHi, west to westHi, south to southHi).forEach { (lo, hi) ->
            assertEquals(floorTop, hi.y, 1e-4f, "the deck is flush with the floor's top")
            assertEquals(floorBottom, lo.y, 1e-4f, "as thick as the floor")
        }
        val (wallLo, _) = bounds(obj("[Swim] North wall"))
        val (_, southWallHi) = bounds(obj("[Swim] South wall"))
        val (westWallLo, _) = bounds(obj("[Swim] West wall"))
        assertEquals(wallLo.z, northHi.z, 1e-4f, "the north deck meets the north wall")
        assertEquals(southWallHi.z, south.z, 1e-4f, "the south deck meets the south wall")
        assertEquals(westWallLo.x, westHi.x, 1e-4f, "the west deck meets the west wall")
        assertEquals(northHi.z, west.z, 1e-4f); assertEquals(south.z, westHi.z, 1e-4f)
        listOf(northHi, southHi).forEach {
            assertEquals(FeatureShowcase.SWIM_MAX_X, it.x, 1e-4f, "it reaches the floor's edge")
        }
        val nearEdge = FeatureShowcase.FLOOR_CENTER.z + FeatureShowcase.FLOOR_HALF.z
        assertEquals(nearEdge, southHi.z, 1e-4f, "up to the near edge")
        val deck = FeatureShowcase.SWIM_DECK - 1e-4f
        assertTrue(northHi.z - north.z >= deck && westHi.x - west.x >= deck, "the deck is narrower than 3 m")
        val swim = ShowcaseLayout.footprint("swim")
        listOf(north, northHi, west, westHi, south, southHi).forEach {
            assertTrue(swim.contains(it), "deck corner $it outside Swim")
        }
        FeatureShowcase.ZONE_FLOORS.forEach { (zone, f) ->
            listOf(north to northHi, west to westHi, south to southHi).forEach { (lo, hi) ->
                val box = ShowcaseLayout.Footprint(lo.x, hi.x, lo.z, hi.z)
                assertTrue(f.gapTo(box) >= 0f, "the deck overlaps ${zone.key}")
            }
        }
    }

    @Test
    fun `the Surfaces skater swims`() {
        assertEquals(WaterResponse.SWIM, skater.getComponent<PlayerController>()!!.waterResponse)
        assertNotNull(skater.getComponent<SwimComponent>())
        assertEquals(1, skater.components.count { it is SwimComponent })
    }

    @Test
    fun `the legend has a Swim button naming swimming, diving, breath and recall on R and Y`() {
        val button = obj(FeatureShowcase.focusButtonName("swim")).getComponent<UIButtonComponent>()!!
        assertEquals("showcase.area.swim", button.labelKey)
        listOf("showcase.properties" to listOf("swim", "dive", "breath", "R / Y"),
            "showcase_fr.properties" to listOf("nager", "plonger", "souffle", "R / Y")).forEach { (table, words) ->
            val strings = Properties().apply { File("assets/Data/strings/game/$table").reader(Charsets.UTF_8).use { load(it) } }
            val label = strings.getProperty("showcase.area.swim") ?: error("$table has no Swim legend")
            words.forEach { assertTrue(label.contains(it), "$table: '$label' names $it") }
            assertNotNull(strings.getProperty("showcase.map.swim"), "$table has the Swim map label")
        }
    }
}
