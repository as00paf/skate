package com.pafoid.skate.engine.animation

import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.Component
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class AnimationLodTest {
    private val lod = AnimationLodSettings(nearDistance = 10f, farDistance = 20f, midRate = 20f, farRate = 5f, offscreenRate = 2f)

    @Test
    fun Lod_IntervalFollowsDistanceBandsAndVisibility() {
        assertEquals(0f, lod.intervalFor(visible = true, distance = 5f))
        assertEquals(0f, lod.intervalFor(visible = true, distance = 10f))
        assertEquals(0.05f, lod.intervalFor(visible = true, distance = 15f), 1e-6f)
        assertEquals(0.2f, lod.intervalFor(visible = true, distance = 50f), 1e-6f)
        assertEquals(0.5f, lod.intervalFor(visible = false, distance = 5f), 1e-6f)
    }

    @Test
    fun Lod_NoViewerSkipsDistanceBands_DisabledOrZeroRateUpdatesEveryFrame() {
        assertEquals(0f, lod.intervalFor(visible = true, distance = null))
        assertEquals(0f, lod.copy(enabled = false).intervalFor(visible = false, distance = 100f))
        assertEquals(0f, lod.copy(farRate = 0f).intervalFor(visible = true, distance = 100f))
    }

    @Test
    fun Lod_SanitizedClampsNegativesAndKeepsFarBeyondNear() {
        val s = AnimationLodSettings(nearDistance = 30f, farDistance = 10f, midRate = -1f, farRate = -2f, offscreenRate = -3f).sanitized()
        assertEquals(AnimationLodSettings(nearDistance = 30f, farDistance = 30f, midRate = 0f, farRate = 0f, offscreenRate = 0f), s)
    }

    @Test
    fun Lod_RoundTripsWithTheAnimatorThroughTheSceneSerializer() {
        val animator = Animator().apply { this.lod = this@AnimationLodTest.lod.copy(enabled = false) }
        val json = Serializer().json
        val back = json.decodeFromString(Component.serializer(), json.encodeToString(Component.serializer(), animator)) as Animator
        assertEquals(animator.lod, back.lod)
    }

    @Test
    fun UpdateGate_ZeroIntervalUpdatesEveryFrame() {
        val gate = AnimationUpdateGate()
        assertEquals(0.016f, gate.consume(0f, 0.016f), 1e-6f)
        assertEquals(0.016f, gate.consume(0f, 0.016f), 1e-6f)
    }

    @Test
    fun UpdateGate_SkipsThenCatchesUpWithAccumulatedTime() {
        val gate = AnimationUpdateGate()
        assertEquals(0f, gate.consume(0.1f, 0.04f))
        assertEquals(0f, gate.consume(0.1f, 0.04f))
        assertEquals(0.12f, gate.consume(0.1f, 0.04f), 1e-6f)
        assertEquals(0f, gate.consume(0.1f, 0.04f))
    }

    @Test
    fun UpdateGate_ComingCloseFlushesAccumulatedTime() {
        val gate = AnimationUpdateGate()
        gate.consume(1f, 0.3f)
        assertEquals(0.4f, gate.consume(0f, 0.1f), 1e-6f)
    }

    @Test
    fun FrustumVisibility_ReportsTheCameraPosition() {
        val view = Matrix4f().lookAt(Vector3f(3f, 2f, 10f), Vector3f(0f, 0f, 0f), Vector3f(0f, 1f, 0f))
        val vis = FrustumVisibility { Matrix4f().perspective(1f, 1f, 0.1f, 100f) to view }
        vis.beginFrame()
        val p = vis.viewerPosition(Vector3f())
        assertEquals(3f, p.x, 1e-4f)
        assertEquals(2f, p.y, 1e-4f)
        assertEquals(10f, p.z, 1e-4f)
    }
}
