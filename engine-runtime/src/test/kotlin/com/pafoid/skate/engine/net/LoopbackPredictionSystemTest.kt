package com.pafoid.skate.engine.net

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LoopbackPredictionSystemTest {
    private val dt = 1f / 60f

    /** Always moves +x at 2 m/s, quantized like a real deterministic step. */
    private val walker = object : PredictionModel {
        override val step = PredictionStep { go, input, step ->
            val t = go.getComponent<Transform>()!!.translation
            t.x = Quantize.toFloat(Quantize.toInt(t.x + input[0] * 2f * step, TransformReplicator.POS_SCALE), TransformReplicator.POS_SCALE)
        }
        override fun demoInput(view: GameObject, tick: Int) = byteArrayOf(1)
    }

    private val origin = Vector3f(10f, 0.5f, -3f)
    private val demo = LoopbackPredictionComponent("test-walker", latencyMs = 100, serverView = "S", predictedView = "P", interpolatedView = "I")
    private val scene = Scene("Demo").apply {
        addChild(GameObject("Session").addComponent(Transform(Vector3f(origin))).addComponent(demo))
        listOf("S", "P", "I").forEach { addChild(GameObject(it).addComponent(Transform())) }
    }
    private val system = LoopbackPredictionSystem().also { it.init(scene) }

    private fun x(name: String) = scene.children.single { it.name == name }.getComponent<Transform>()!!.translation.x - origin.x

    init { PredictionModels.register("test-walker", walker) }

    @Test
    fun LoopbackDemo_MirrorsServerPredictionAndInterpolationRelativeToTheSessionObject() {
        scene.isRunning = true
        repeat(180) { system.fixedUpdate(dt) }

        val server = x("S")
        assertTrue(server > 2f, "server at $server")
        // The owner sees its newest inputs at once: ahead of the server by the inputs still in flight (100 ms at 2 m/s).
        val lead = x("P") - server
        assertTrue(lead in 0f..0.3f, "prediction lead $lead")
        assertTrue(server - x("I") > 0.3f, "interpolated copy lags: ${server - x("I")}") // RTT + interpolation delay
        assertEquals(origin.y, scene.children.single { it.name == "S" }.getComponent<Transform>()!!.translation.y)
        assertEquals(0, demo.session!!.predicting.predictor!!.correctionCount)
        assertTrue(demo.interpolationLag > 0.3f)
    }

    @Test
    fun LoopbackDemo_LatencyChangeRestartsAndStoppingThePlayEndsTheSession() {
        scene.isRunning = true
        repeat(10) { system.fixedUpdate(dt) }
        val first = assertNotNull(demo.session)

        demo.latencyMs = 50
        system.fixedUpdate(dt)
        assertNotSame(first, demo.session)
        assertEquals(50, demo.session!!.latencyMs)

        scene.isRunning = false
        system.fixedUpdate(dt)
        assertNull(demo.session)
    }

    @Test
    fun LoopbackDemo_ProjectNetSettingsChangeRestartsTheSessionWithThem() {
        try {
            scene.isRunning = true
            system.fixedUpdate(dt)
            val first = assertNotNull(demo.session)
            assertEquals(NetConfig(), first.config)

            NetSettings.config = NetConfig().withInterpolationDelayMs(300)
            system.fixedUpdate(dt)
            assertNotSame(first, demo.session)
            assertEquals(300, demo.session!!.config.interpolationDelayMs)
        } finally {
            NetSettings.config = NetConfig()
        }
    }

    @Test
    fun LoopbackSession_AdvanceKeepsRealTimeAtAnyTickRate() {
        listOf(60 to 60, 30 to 30, 120 to 120).forEach { (tickRate, expected) ->
            val session = LoopbackPredictionSession(walker, 0, 0, NetConfig().withTickRate(tickRate))
            val ticks = (1..60).sumOf { session.advance(dt) }
            session.close()
            assertEquals(expected, ticks, "one second at $tickRate Hz")
        }
    }

    @Test
    fun LoopbackDemo_FindsViewObjectsAtAnyDepth() {
        // Views are object pickers listing every scene object, so a nested view must be mirrored too.
        val group = GameObject("Views")
        val nested = GameObject("Nested").addComponent(Transform())
        group.addChild(nested)
        scene.addChild(group)
        demo.serverView = "Nested"
        scene.isRunning = true
        repeat(120) { system.fixedUpdate(dt) }
        assertTrue(nested.getComponent<Transform>()!!.translation.x - origin.x > 1f)
    }

    @Test
    fun LoopbackDemo_UnknownModelDoesNothing() {
        demo.modelId = "missing"
        scene.isRunning = true
        repeat(10) { system.fixedUpdate(dt) }
        assertNull(demo.session)
        assertEquals(0f, x("S") + origin.x)
    }

    // A single-player scene pays for the simulated session only while the camera is at the demo.
    private fun viewedFrom(viewer: Vector3f) = LoopbackPredictionSystem { viewer }.also {
        scene.children.single { go -> go.name == "Session" }.getComponent<Transform>()!!.worldMatrix.translation(origin)
        it.init(scene)
    }

    @Test
    fun LoopbackDemo_CameraFarFromTheDemoRunsNoSessionAndMovesNothing() {
        val viewer = Vector3f(origin).add(0f, 0f, demo.activeRadius + 1f)
        val far = viewedFrom(viewer)
        scene.isRunning = true
        repeat(120) { far.fixedUpdate(dt) }
        assertNull(demo.session)
        listOf("S", "P", "I").forEach { assertEquals(-origin.x, x(it), it) }

        viewer.set(origin).add(0f, 0f, demo.activeRadius - 1f) // walks up to the station: the session starts
        repeat(60) { far.fixedUpdate(dt) }
        assertNotNull(demo.session)
        assertTrue(x("S") > 0f)

        viewer.set(origin).add(demo.activeRadius + 1f, 0f, 0f) // walks away: the session stops and frees its endpoints
        far.fixedUpdate(dt)
        assertNull(demo.session)
        assertEquals(0f, demo.predictionError)
        assertEquals(0f, demo.interpolationLag)
    }

    @Test
    fun LoopbackDemo_ZeroActiveRadiusRunsAtAnyDistance() {
        demo.activeRadius = 0f
        val system = viewedFrom(Vector3f(origin).add(1e4f, 0f, 0f))
        scene.isRunning = true
        repeat(10) { system.fixedUpdate(dt) }
        assertNotNull(demo.session)
    }

    @Test
    fun LoopbackSystem_SceneWithoutDemoDoesNoWork() {
        var viewerReads = 0
        val single = Scene("Single-player").apply { addChild(GameObject("Player").addComponent(Transform())) }
        val system = LoopbackPredictionSystem { viewerReads++; Vector3f() }.also { it.init(single) }
        single.isRunning = true
        repeat(120) { system.fixedUpdate(dt) }
        assertEquals(0, viewerReads, "the system looked up the camera without any demo in the scene")
    }
}
