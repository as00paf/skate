package com.pafoid.skate.engine.render.lighting

import com.pafoid.skate.engine.ecs.components.MAX_BONES
import org.joml.Matrix4f
import org.joml.Vector3f
import java.nio.FloatBuffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LightingTest {
    private fun point(x: Float, intensity: Float = 1f, q: Float = 0.032f, l: Float = 0.1f) =
        LightData(LightType.POINT, Vector3f(x, 0f, 0f), Vector3f(), Vector3f(intensity), 1f, l, q)

    @Test
    fun LightRange_AttenuatesToCutoffAndGrowsWithIntensity() {
        val r1 = LightRange.of(1f, 1f, 0.1f, 0.032f)
        val r10 = LightRange.of(10f, 1f, 0.1f, 0.032f)
        assertEquals(1f, 1f / (1f + 0.1f * r1 + 0.032f * r1 * r1) * 256f, 0.02f)
        assertTrue(r10 > r1)
        assertEquals(0f, LightRange.of(0f, 1f, 0.1f, 0.032f))
    }

    @Test
    fun LightCulling_RejectsLightsOutOfReach() {
        val lights = listOf(point(0f), point(500f))
        val out = IntArray(4)
        val n = LightCulling.select(lights, Vector3f(1f, 0f, 0f), 1f, out)
        assertEquals(1, n); assertEquals(0, out[0])
    }

    @Test
    fun LightCulling_BoundsRadiusExtendsReach() {
        val l = point(0f)
        val far = Vector3f(l.range + 5f, 0f, 0f)
        assertEquals(0, LightCulling.select(listOf(l), far, 1f, IntArray(2)))
        assertEquals(1, LightCulling.select(listOf(l), far, 10f, IntArray(2)))
    }

    @Test
    fun LightCulling_KeepsStrongestWhenOverCapacity() {
        val lights = (0 until 70).map { point(0f, intensity = 1f + it) } // same spot, later = stronger
        val out = IntArray(LightCulling.MAX_LIGHTS_PER_OBJECT)
        val n = LightCulling.select(lights, Vector3f(), 0f, out)
        assertEquals(16, n)
        assertEquals((54..69).toSet(), out.toSet())
        assertEquals(16, out.toSet().size)
    }

    @Test
    fun LightPacking_Writes64BytesPerLightAndCapsAt64() {
        val buf = FloatBuffer.allocate(LightPacking.MAX_LIGHTS * LightPacking.FLOATS_PER_LIGHT)
        val spot = LightData(LightType.SPOT, Vector3f(1f, 2f, 3f), Vector3f(0f, -1f, 0f), Vector3f(0.5f), 1f, 0.1f, 0.2f, 0.9f, 0.8f)
        assertEquals(1, LightPacking.pack(listOf(spot), buf))
        assertEquals(16, buf.position())
        assertEquals(1f, buf.get(7)); assertEquals(0.9f, buf.get(11)); assertEquals(0.8f, buf.get(15))
        buf.clear()
        assertEquals(64, LightPacking.pack(List(100) { point(0f) }, buf))
    }

    @Test
    fun ModelBounds_CentersAndScalesToWorld() {
        val b = ModelBounds.compute(listOf(floatArrayOf(0f, 0f, 0f, 2f, 0f, 0f)))
        assertEquals(1f, b.center.x); assertEquals(1f, b.radius, 1e-5f)
        val c = Vector3f()
        val r = b.toWorld(Matrix4f().translate(10f, 0f, 0f).scale(3f), c)
        assertEquals(3f, r, 1e-4f); assertEquals(13f, c.x, 1e-4f)
    }

    @Test
    fun LightingShader_LimitsMatchKotlinConstants() {
        val src = javaClass.getResource("/shaders/lighting.glsl")!!.readText() // REN-28 task 1: lights live in the include
        assertTrue("#define MAX_LIGHTS ${LightPacking.MAX_LIGHTS}\n" in src.replace("\r", ""))
        assertTrue("#define MAX_LIGHTS_PER_OBJECT ${LightCulling.MAX_LIGHTS_PER_OBJECT}\n" in src.replace("\r", ""))
    }

    @Test
    fun SkinnedShaders_DeclareSkeletonComponentsJointCount() {
        for (name in listOf("shader_3d_default.glsl", "shader_3d_picking.glsl", "shadow.glsl", "selection_mask.glsl")) {
            val src = javaClass.getResource("/shaders/$name")!!.readText()
            assertTrue("#define MAX_BONES $MAX_BONES " in src, name) // GlslToGles finds it by name on GL ES 3.0
        }
    }

    @Test
    fun SceneLights_OverTheLimit_KeepTheNearestCamera_InSceneOrder() {
        // Ranges ~88 m at intensity 1: a (x=0) and b (x=10) contain the camera at x=5 and tie on the first key
        val a = point(0f); val b = point(10f); val far = point(200f); val c = point(4f)
        val lights = mutableListOf(a, far, b, c)
        SceneLights.keepNearest(lights, 2, Vector3f(5f, 0f, 0f))
        assertEquals(listOf(a, c), lights, "far is outside its range; a and b tie at 5 m, so the later one goes")
    }

    @Test
    fun SceneLights_UnderTheLimit_OrWithoutACamera_KeepSceneOrder() {
        val a = point(0f); val b = point(10f); val c = point(4f)
        assertEquals(listOf(a, b, c), SceneLights.keepNearest(mutableListOf(a, b, c), 3, Vector3f()))
        assertEquals(listOf(a, b), SceneLights.keepNearest(mutableListOf(a, b, c), 2, null))
        assertEquals(emptyList(), SceneLights.keepNearest(mutableListOf(a), 0, Vector3f()))
    }
}
