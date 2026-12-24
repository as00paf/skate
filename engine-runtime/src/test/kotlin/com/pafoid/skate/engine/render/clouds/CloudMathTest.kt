package com.pafoid.skate.engine.render.clouds

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

class CloudMathTest {
    private fun reference(height: Double, dirY: Double, altitude: Double): Double {
        val r = CloudMath.PLANET_RADIUS.toDouble()
        val b = (r + height) * dirY
        val c = (r + height) * (r + height) - (r + altitude) * (r + altitude)
        val disc = b * b - c
        if (disc < 0) return -1.0
        val near = -b - sqrt(disc)
        val far = -b + sqrt(disc)
        return if (near > 0) near else if (far > 0) far else -1.0
    }

    @Test
    fun ShellDistance_StraightUp_IsTheHeightDifference() {
        assertEquals(1500f, CloudMath.shellDistance(0f, 1f, 1500f), 0.01f)
        assertEquals(1000f, CloudMath.shellDistance(500f, 1f, 1500f), 0.01f)
    }

    @Test
    fun ShellDistance_AtTheHorizon_FollowsTheCurve() {
        val expected = sqrt(2.0 * CloudMath.PLANET_RADIUS * 1500.0 + 1500.0 * 1500.0).toFloat()
        assertEquals(expected, CloudMath.shellDistance(0f, 0f, 1500f), expected * 1e-4f)
    }

    @Test
    fun ShellDistance_MatchesDoublePrecision() {
        for (height in listOf(0f, 2f, 800f, 3000f)) for (step in -20..20) {
            val dirY = step / 20f
            val expected = reference(height.toDouble(), dirY.toDouble(), 1500.0)
            val actual = CloudMath.shellDistance(height, dirY, 1500f)
            if (expected < 0) {
                assertEquals(-1f, actual, "height $height dirY $dirY")
            } else {
                val tolerance = maxOf(0.5f, expected.toFloat() * 1e-4f)
                assertEquals(expected.toFloat(), actual, tolerance, "height $height dirY $dirY")
            }
        }
    }

    @Test
    fun ShellDistance_AboveTheLayerLookingUp_Misses() {
        assertEquals(-1f, CloudMath.shellDistance(5000f, 0.5f, 1500f))
        assertEquals(3500f, CloudMath.shellDistance(5000f, -1f, 1500f), 0.01f)
    }

    @Test
    fun ShellSegment_BelowInsideAndAbove() {
        val below = CloudMath.shellSegment(0f, 1f, 1500f, 1000f)
        assertEquals(1500f, below?.first ?: -1f, 0.01f)
        assertEquals(2500f, below?.second ?: -1f, 0.01f)
        val inside = CloudMath.shellSegment(2000f, 1f, 1500f, 1000f)
        assertEquals(0f, inside?.first ?: -1f, 0.01f)
        assertEquals(500f, inside?.second ?: -1f, 0.01f)
        val above = CloudMath.shellSegment(4000f, -1f, 1500f, 1000f)
        assertEquals(1500f, above?.first ?: -1f, 0.01f)
        assertEquals(2500f, above?.second ?: -1f, 0.01f)
        assertNull(CloudMath.shellSegment(4000f, 1f, 1500f, 1000f))
    }

    @Test
    fun LayerHeight_AtTheShell_IsTheShellsAltitude() {
        for (height in listOf(0f, 800f)) for (dirY in listOf(0f, 0.02f, 0.1f, 0.5f, 1f)) {
            val t = CloudMath.shellDistance(height, dirY, 1500f)
            assertEquals(1500f, CloudMath.layerHeight(height, dirY, t), 1f, "height $height dirY $dirY")
        }
    }

    @Test
    fun HeightGradient_IsZeroOutsideTheLayer_AndCumulusIsTaller() {
        assertEquals(0f, CloudMath.heightGradient(0.5f, -0.1f))
        assertEquals(0f, CloudMath.heightGradient(0.5f, 1.1f))
        assertTrue(CloudMath.heightGradient(1f, 0.5f) > 0.9f)
        assertEquals(0f, CloudMath.heightGradient(0f, 0.5f), 1e-6f)
    }

    @Test
    fun FlatDensity_GrowsWithCoverage_AndVanishesWithoutIt() {
        assertEquals(0f, CloudMath.flatDensity(0.6f, 0.5f, 0f, 0.3f, 1f))
        val low = CloudMath.flatDensity(0.6f, 0.5f, 0.5f, 0.3f, 1f)
        val high = CloudMath.flatDensity(0.6f, 0.5f, 0.9f, 0.3f, 1f)
        assertTrue(high > low, "$high <= $low")
        assertEquals(high * 2f, CloudMath.flatDensity(0.6f, 0.5f, 0.9f, 0.3f, 2f), 1e-5f)
        val eroded = CloudMath.flatDensity(0.6f, 0.9f, 0.5f, 1f, 1f)
        assertTrue(eroded < CloudMath.flatDensity(0.6f, 0.9f, 0.5f, 0f, 1f), "erosion")
    }

    @Test
    fun HenyeyGreenstein_IntegratesToOneOverTheSphere() {
        for (g in listOf(0f, 0.3f, 0.8f, -0.3f)) {
            val n = 4000
            var sum = 0.0
            for (i in 0 until n) {
                val theta = (i + 0.5) * PI / n
                sum += CloudLighting.henyeyGreenstein(cos(theta).toFloat(), g) * 2 * PI * sin(theta) * (PI / n)
            }
            assertEquals(1.0, sum, 0.02, "g $g")
        }
    }

    @Test
    fun DualPhase_IsOneWhenIsotropic_AndBrightestTowardsTheSun() {
        assertEquals(1f, CloudLighting.dualPhase(0.3f, 0f, 0f), 1e-4f)
        assertTrue(CloudLighting.dualPhase(1f, 0.8f, 0.3f) > CloudLighting.dualPhase(0f, 0.8f, 0.3f))
        assertTrue(CloudLighting.dualPhase(-1f, 0.8f, 0.3f) > CloudLighting.dualPhase(0f, 0.8f, 0.3f), "back lobe")
    }

    @Test
    fun BeerAndPowder() {
        assertEquals(1f, CloudLighting.beer(0f))
        assertEquals(exp(-2f), CloudLighting.beer(2f), 1e-6f)
        assertEquals(1f, CloudLighting.multiScatterBeer(0f), 1e-6f)
        assertEquals(0.7f * exp(-1.5f), CloudLighting.multiScatterBeer(6f), 1e-6f)
        assertTrue(CloudLighting.multiScatterBeer(6f) > 30f * CloudLighting.beer(6f), "thick clouds stay lit")
        assertEquals(1f, CloudLighting.powder(0.1f, 0f), 1e-6f)
        assertTrue(CloudLighting.powder(0.1f, 1f) < CloudLighting.powder(2f, 1f), "thin edges are darker")
    }

    @Test
    fun Integration_DoesNotDependOnTheStepCount() {
        val exact = 3f * (1f - exp(-0.002f * 1500f))
        for (steps in listOf(1, 4, 32, 96)) {
            assertEquals(exact, CloudLighting.integrate(3f, 0.002f, 1500f, steps), 1e-4f, "$steps steps")
        }
    }

    @Test
    fun WindOffset_BlowsTowardsItsDirection() {
        val (x, z) = CloudMath.windOffset(90f, 10f, 2f)
        assertEquals(20f, x, 1e-4f)
        assertEquals(0f, z, 1e-4f)
        val (x0, z0) = CloudMath.windOffset(0f, 10f, 2f)
        assertEquals(0f, x0, 1e-4f)
        assertEquals(20f, z0, 1e-4f)
    }

    @Test
    fun DistanceFade_IsFullNearAndNothingFar() {
        assertEquals(1f, CloudMath.distanceFade(1000f))
        assertEquals(0f, CloudMath.distanceFade(CloudMath.FADE_DISTANCE))
    }
}
