package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.WaterMaterials
import com.pafoid.skate.engine.ecs.components.showcaseIslandTerrain
import com.pafoid.skate.engine.terrain.SHOWCASE_DROP_FLOOR
import com.pafoid.skate.engine.terrain.SHOWCASE_DROP_START
import com.pafoid.skate.engine.terrain.SHOWCASE_SHELF_FLOOR
import com.pafoid.skate.engine.terrain.SHOWCASE_SHELF_END
import com.pafoid.skate.engine.terrain.SHOWCASE_SHELF_START
import com.pafoid.skate.engine.terrain.TerrainGenerator
import com.pafoid.skate.engine.terrain.TerrainLayout
import com.pafoid.skate.engine.terrain.TerrainRecipe
import com.pafoid.skate.engine.terrain.TerrainStep
import com.pafoid.skate.engine.render.water.WaterSchema
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * The showcase island's shelf: past the beaches the sea floor drops below the ocean's shoaling depth before the
 * terrain's square edge, so the surf (shallow-water foam) is a band along the coast and the edge does not show.
 */
class FeatureShowcaseIslandShelfTest {
    private val seaLevel = FeatureShowcase.OCEAN_SEA_LEVEL
    private val shoaling = OceanComponent().shoalingDepth
    private val seeds = listOf(1L, 42L, 7L)
    private val offsets = 0..3

    private fun generator(t: TerrainComponent, seed: Long, offset: Int, recipe: TerrainRecipe = t.recipe) = TerrainGenerator(
        recipe, t.stamps, TerrainLayout(t.sizeMetres, t.sampleSpacing, t.chunkQuads), t.heightScaleMetres, seed, t.seedName, offset,
    )

    private fun island() = showcaseIslandTerrain(FeatureShowcase.ISLAND_PAD_X, FeatureShowcase.ISLAND_PAD_Z, FeatureShowcase.ISLAND_PAD_HEIGHT)

    /** The recipe without the shelf drop: the island as it was before, to compare the beaches. */
    private fun withoutShelf(t: TerrainComponent) = TerrainRecipe(t.recipe.steps.filterNot {
        it is TerrainStep.Falloff && (it.inner == SHOWCASE_SHELF_START || it.inner == SHOWCASE_DROP_START)
    }.map { if (it is TerrainStep.Clamp) TerrainStep.Clamp(-0.08f, it.max) else it })

    /** Distance from the centre along the unit direction ([dx], [dz]) to the first ground under the sea level. */
    private fun coast(g: TerrainGenerator, dx: Float, dz: Float, half: Float): Float {
        var d = 0f
        while (d <= half * 1.5f) {
            if (g.heightAt(dx * d, dz * d) < seaLevel) return d
            d += 0.1f
        }
        return Float.NaN
    }

    private fun directions(n: Int = 72) = (0 until n).map { val a = 2.0 * PI * it / n; cos(a).toFloat() to sin(a).toFloat() }

    @Test
    fun `the recipe drops the shelf below the shoaling depth by the edge`() {
        val t = island()
        val floorMetres = SHOWCASE_SHELF_FLOOR * t.heightScaleMetres
        assertTrue(seaLevel - floorMetres >= shoaling, "the deep floor, $floorMetres m, is at least $shoaling m under the sea")
        assertTrue(SHOWCASE_SHELF_END <= 1f, "the shelf is deep by the middle of each terrain edge")
        assertTrue(t.recipe.steps.any { it is TerrainStep.Clamp && it.min == SHOWCASE_DROP_FLOOR }, "the clamp keeps the drop-off's floor")
        val dropMetres = SHOWCASE_DROP_FLOOR * t.heightScaleMetres
        val absorption = WaterSchema.BUILT_IN.getValue(WaterMaterials.OCEAN).params.getValue(WaterSchema.Param.ABSORPTION_DISTANCE)[0]
        assertTrue(SHOWCASE_DROP_START > SHOWCASE_SHELF_START, "the drop-off is past the shelf")
        assertTrue(seaLevel - dropMetres >= 4f * absorption,
            "the drop-off, $dropMetres m, is at least four ocean absorption distances ($absorption m) deep, so its edge does not show")
    }

    @Test
    fun `the whole terrain border is deeper than the shoaling depth, so its square edge makes no surf`() {
        val t = island()
        val half = t.sizeMetres / 2f
        for (seed in seeds) for (offset in offsets) {
            val g = generator(t, seed, offset)
            var s = -half
            while (s <= half) {
                for ((x, z) in listOf(s to -half, s to half, -half to s, half to s)) {
                    val depth = seaLevel - g.heightAt(x, z)
                    assertTrue(depth >= shoaling, "seed $seed+$offset: the border at ($x, $z) is only $depth m deep")
                }
                s += t.sampleSpacing
            }
        }
    }

    @Test
    fun `the surf is a narrow band just off every beach`() {
        val t = island()
        val half = t.sizeMetres / 2f
        for (seed in seeds) for (offset in offsets) {
            val g = generator(t, seed, offset)
            for ((dx, dz) in directions()) {
                val coast = coast(g, dx, dz, half)
                assertTrue(coast.isFinite() && coast < half, "seed $seed+$offset: no beach toward ($dx, $dz)")
                var d = coast
                var deep = Float.NaN
                while (d <= half * 1.5f) {
                    if (seaLevel - g.heightAt(dx * d, dz * d) >= shoaling) { deep = d; break }
                    d += 0.1f
                }
                assertTrue(deep.isFinite() && deep <= half, "seed $seed+$offset: no deep water before the edge toward ($dx, $dz)")
                val band = deep - coast
                assertTrue(band in 1f..12f, "seed $seed+$offset: the surf band toward ($dx, $dz) is $band m wide (coast $coast m)")
            }
        }
    }

    @Test
    fun `the beaches stay where they were`() {
        val t = island()
        val half = t.sizeMetres / 2f
        for (seed in seeds) {
            val now = generator(t, seed, 0)
            val before = generator(t, seed, 0, withoutShelf(t))
            for ((dx, dz) in directions(36)) {
                val a = coast(now, dx, dz, half)
                val b = coast(before, dx, dz, half)
                assertEquals(b, a, 1f, "seed $seed: the coast toward ($dx, $dz) moved from $b to $a m")
            }
            assertEquals(FeatureShowcase.ISLAND_PAD_HEIGHT, now.heightAt(FeatureShowcase.ISLAND_PAD_X, FeatureShowcase.ISLAND_PAD_Z), 1e-3f, "the ramp's pad")
            assertTrue(abs(now.heightAt(0f, 0f) - before.heightAt(0f, 0f)) < 1e-4f, "the middle is unchanged")
        }
    }
}
