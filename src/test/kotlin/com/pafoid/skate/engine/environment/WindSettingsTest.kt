package com.pafoid.skate.engine.environment

import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.Range
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WindSettingsTest {
    private val fields = EnvironmentComponent::class.java.declaredFields

    @Test
    fun numericWindFields_AreBounded() {
        val expected = mapOf(
            "windDirection" to (0.0 to 360.0),
            "windSpeed" to (0.0 to WindField.MAX_SPEED.toDouble()),
            "windGustStrength" to (0.0 to 1.0),
            "windGustScale" to (0.0 to WindField.MAX_GUST_SCALE.toDouble()),
            "windTurbulence" to (0.0 to 1.0),
        )
        for ((name, bounds) in expected) {
            val r = checkNotNull(fields.first { it.name == name }.getAnnotation(Range::class.java)) { "$name has a @Range" }
            assertEquals(bounds, r.min to r.max, name)
            assertTrue(r.step > 0.0, "$name drags at a sensible step")
        }
        assertEquals(WindField.MAX_SPEED.toDouble(), WindField.MAX_SPEED_D)
        assertEquals(WindField.MAX_GUST_SCALE.toDouble(), WindField.MAX_GUST_SCALE_D)
        assertTrue(WindField.STORM <= WindField.MAX_SPEED, "every preset fits the range")
    }

    @Test
    fun valuesOutsideTheRanges_AreClampedByTheEngine() {
        val env = EnvironmentComponent(windSpeed = -4f, windGustStrength = 3f, windGustScale = -1f, windTurbulence = 9f)
        val wind = env.wind()
        assertEquals(0f, wind.speed)
        assertEquals(1f, wind.gustStrength)
        assertEquals(0f, wind.gustScale)
        assertEquals(1f, wind.turbulence)

        wind.set(Float.NaN, 999f, Float.NaN, 9999f, -1f)
        assertEquals(WindField.MAX_SPEED, wind.speed)
        assertEquals(0f, wind.gustStrength)
        assertEquals(WindField.MAX_GUST_SCALE, wind.gustScale)
        assertEquals(0f, wind.turbulence)
        assertTrue(wind.dirX.isFinite() && wind.dirZ.isFinite())
    }

    @Test
    fun theStrongestGusts_NeverReverseTheWind() {
        val env = EnvironmentComponent(windDirection = 90f, windSpeed = 8f, windGustStrength = 5f, windGustScale = 10f)
        val wind = env.wind()
        val out = Vector3f()
        for (i in 0 until 400) {
            wind.sample(i * 0.37f, i * 0.11f, i * 0.05f, out)
            assertTrue(out.x >= -1e-4f, "blows towards +X at sample $i: $out")
        }
    }
}
