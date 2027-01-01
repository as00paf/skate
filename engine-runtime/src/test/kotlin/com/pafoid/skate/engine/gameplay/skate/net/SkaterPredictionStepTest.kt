package com.pafoid.skate.engine.gameplay.skate.net
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.skate.player.SkateControllerConfig
import com.pafoid.skate.engine.gameplay.skate.player.SkateState
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.net.ClientPredictor
import com.pafoid.skate.engine.net.InputCommand
import com.pafoid.skate.engine.net.LoopbackPredictionSession
import com.pafoid.skate.engine.net.NET_STATE_SIZE
import com.pafoid.skate.engine.net.NetState
import com.pafoid.skate.engine.net.NetworkIdentity
import com.pafoid.skate.engine.net.PredictionModel
import com.pafoid.skate.engine.net.PredictionStep
import com.pafoid.skate.engine.net.ReplicationSchema
import com.pafoid.skate.testing.orFail
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.sqrt

class SkaterPredictionStepTest {

    private val config = SkateControllerConfig()
    private val step = SkaterPredictionStep(config)
    private val dt = 1f / 60f
    private val schema = ReplicationSchema()

    private fun skater() = GameObject("skater").also { it.addComponent(Transform()); it.addComponent(NetState()) }
    private fun GameObject.pos() = requireComponent<Transform>().translation

    /** Every branch of the step: push, carve both ways, ollie, brake and roll. */
    private val script: List<SkaterNetInput> =
        List(70) { SkaterNetInput(push = true) } +
            List(20) { SkaterNetInput() } +
            List(10) { SkaterNetInput(push = true, mongo = true) } +
            List(45) { SkaterNetInput(steer = 0.8f) } +
            List(5) { SkaterNetInput(steer = -0.3f, ollie = true) } +
            List(60) { SkaterNetInput(steer = -1f) } +
            List(30) { SkaterNetInput(steer = 0.4f, push = true, ollie = it % 20 < 2) } +
            List(40) { SkaterNetInput(brake = true) } +
            List(20) { SkaterNetInput() }

    /**
     * The client decodes the state into its object before each step and re-captures (quantizes) after it. The predictor
     * keeps 128 inputs pending.
     */
    @Test
    fun SkaterNet_ServerAndClientStepToIdenticalStatesFromTheSameInputs() {
        val server = skater()
        val client = skater()
        val predictor = ClientPredictor(schema, step, dt)
        predictor.attach(client, schema.capture(server))
        val serverStates = ArrayList<IntArray>()

        script.forEachIndexed { i, input ->
            step.step(server, input.encode(), dt)
            serverStates += schema.capture(server)
            predictor.predict(InputCommand(i + 1, input.encode()))
            assertArrayEquals(serverStates[i], predictor.predictedState, "step ${i + 1}")
        }

        val acked = script.size - 40
        predictor.reconcile(acked, serverStates[acked - 1])
        assertArrayEquals(serverStates.last(), predictor.predictedState)
        assertEquals(0f, predictor.lastErrorDistance)
        assertEquals(0, predictor.correctionCount)
        assertTrue(script.any { it.ollie } && serverStates.any { it[schema.fieldCount - NET_STATE_SIZE + SkaterPredictionStep.STATE] == SkateState.AIR.ordinal })
    }

    private fun loopback(latencyMs: Int, lossPercent: Int, ticks: Int): Triple<LoopbackPredictionSession, Map<Int, IntArray>, Map<Int, IntArray>> {
        val serverStates = HashMap<Int, IntArray>()
        val clientStates = HashMap<Int, IntArray>()
        lateinit var session: LoopbackPredictionSession
        val skate = SkaterPredictionModel(config)
        val recording = object : PredictionModel {
            override val step = PredictionStep { go, input, dt ->
                skate.step.step(go, input, dt)
                val serverPlayer = session.serverPlayer
                if (go === serverPlayer) {
                    val owner = serverPlayer.requireComponent<NetworkIdentity>().ownerClientId
                    serverStates[session.server.lastProcessedInput(owner)] = schema.capture(go)
                }
            }
            override fun demoInput(view: GameObject, tick: Int) = skate.demoInput(view, tick)
        }
        session = LoopbackPredictionSession(recording, latencyMs, lossPercent)
        repeat(ticks) {
            val sentBefore = session.lastInputSeq
            session.step()
            if (session.lastInputSeq != sentBefore) {
                val predicted = session.predicting.predictor.orFail().predictedState.orFail()
                clientStates[session.lastInputSeq] = predicted.copyOf()
            }
        }
        return Triple(session, serverStates, clientStates)
    }

    @Test
    fun SkaterNet_LoopbackClientMatchesTheServerBitForBitUnderLatency() {
        val (session, serverStates, clientStates) = loopback(latencyMs = 120, lossPercent = 0, ticks = 900)

        val common = serverStates.keys intersect clientStates.keys
        assertTrue(common.size > 800, "inputs compared: ${common.size}")
        common.forEach { seq -> assertArrayEquals(serverStates[seq], clientStates[seq], "input $seq") }
        val predictor = session.predicting.predictor.orFail()
        assertEquals(0, predictor.correctionCount)
        assertEquals(0f, predictor.lastErrorDistance)
        val serverPos = session.serverPlayer.orFail().pos()
        assertTrue(serverPos.length() > 0.5f, "server player at $serverPos")
        session.close()
    }

    /**
     * An input whose three redundant copies are all dropped never reaches the server, so the client mispredicts until
     * the next snapshot.
     */
    @Test
    fun SkaterNet_InputsLostOnTheWireAreCorrectedAndThePredictionConverges() {
        val (session, serverStates, clientStates) = loopback(latencyMs = 120, lossPercent = 15, ticks = 900)

        val common = (serverStates.keys intersect clientStates.keys).sorted()
        val mismatched = common.filter { !serverStates[it].orFail().contentEquals(clientStates[it].orFail()) }
        assertTrue(common.size > 600, "inputs compared: ${common.size}")
        assertTrue(mismatched.size < common.size / 10, "mismatched ${mismatched.size} of ${common.size}")
        common.takeLast(30).forEach { seq -> assertArrayEquals(serverStates[seq], clientStates[seq], "input $seq") }
        session.close()
    }

    @Test
    fun SkaterNet_PushesUpToSpeedThenRollsToIdle() {
        val go = skater()
        repeat(600) { step.step(go, SkaterNetInput(push = true).encode(), dt) }
        val speed = SkaterPredictionStep.speed(go)
        assertTrue(speed in 4.5f..config.push.noGainSpeed, "$speed m/s")
        assertEquals(SkateState.PUSH, SkaterPredictionStep.state(go))
        assertEquals(0f, go.pos().x, 1e-3f)
        assertTrue(go.pos().z > 10f)

        repeat(60 * 40) { step.step(go, SkaterNetInput().encode(), dt) }
        assertEquals(0f, SkaterPredictionStep.speed(go))
        assertEquals(SkateState.IDLE, SkaterPredictionStep.state(go))
    }

    @Test
    fun SkaterNet_OllieLiftsOffOnThePressAndLandsOnTheGround() {
        val go = skater()
        repeat(60) { step.step(go, SkaterNetInput(push = true).encode(), dt) }
        var peak = 0f
        var airTicks = 0
        repeat(120) { i ->
            step.step(go, SkaterNetInput(ollie = true).encode(), dt)
            if (SkaterPredictionStep.state(go) == SkateState.AIR) airTicks++
            peak = maxOf(peak, go.pos().y)
            if (i > 0 && SkaterPredictionStep.state(go) != SkateState.AIR) return@repeat
        }
        val takeOff = config.air.ollieImpulse / config.prediction.mass
        assertEquals(takeOff * takeOff / (2 * config.prediction.gravity), peak, 0.05f)
        assertEquals(config.prediction.groundY, go.pos().y)
        assertTrue(airTicks in 40..55, "air ticks $airTicks")
        assertTrue(SkaterPredictionStep.state(go) != SkateState.AIR)
    }

    @Test
    fun SkaterNet_ReadsTheSkatersOwnComponentTuning() {
        val go = skater().also { it.addComponent(SkateStateComponent().apply { push.noGainSpeed = 1f }) }
        repeat(42) { step.step(go, SkaterNetInput(push = true).encode(), dt) }
        assertEquals(1f, SkaterPredictionStep.speed(go), 0.05f, "the component's, not the config's")
    }

    @Test
    fun SkaterNet_SteeringRightTurnsTheRiderLikeTheStick() {
        val go = skater()
        repeat(60) { step.step(go, SkaterNetInput(push = true).encode(), dt) }
        repeat(30) { step.step(go, SkaterNetInput(steer = 1f).encode(), dt) }
        assertTrue(go.requireComponent<Transform>().rotation.y < -10f)
    }

    @Test
    fun SkaterNet_RidesAlongTheHeadingOfItsOrientation() {
        val go = skater()
        go.requireComponent<Transform>().setOrientation(Quaternionf().rotationY(Math.toRadians(30.0).toFloat()))
        repeat(60) { step.step(go, SkaterNetInput(push = true).encode(), dt) }
        val p = go.pos()
        assertEquals(30.0, Math.toDegrees(kotlin.math.atan2(p.x, p.z).toDouble()), 0.5)
        assertEquals(30f, go.requireComponent<Transform>().rotation.y)
    }

    @Test
    fun SkaterNet_AnOffGridOrientationIsReadBackOnTheGrid() {
        val go = skater()
        go.requireComponent<Transform>().setOrientation(Quaternionf().rotationY(Math.toRadians(30.001).toFloat()))
        step.step(go, SkaterNetInput().encode(), dt)
        val t = go.requireComponent<Transform>()
        assertEquals(Vector3f(0f, 30f, 0f), t.rotation)
        val want = Quaternionf().rotationY(Math.toRadians(30.0).toFloat())
        assertEquals(0f, want.difference(Quaternionf(t.orientation)).angle(), 1e-5f)
    }

    @Test
    fun SkaterNet_WritesOnlyValuesOnTheReplicationGrid() {
        val go = skater()
        script.forEach { input ->
            step.step(go, input.encode(), dt)
            val state = schema.capture(go)
            val copy = skater().also { schema.apply(it, state) }
            assertEquals(go.pos(), copy.pos())
            assertArrayEquals(state, schema.capture(copy))
        }
        val yaw = go.requireComponent<Transform>().rotation.y
        assertEquals(yaw, Math.round(yaw * SkaterPredictionStep.YAW_SCALE) / SkaterPredictionStep.YAW_SCALE)
    }

    @Test
    fun SkaterNetInput_RoundTripsAndTreatsShortPayloadsAsNoInput() {
        val input = SkaterNetInput(steer = -0.5f, push = true, ollie = true)
        val decoded = SkaterNetInput.decode(input.encode())
        assertEquals(-0.5f, decoded.steer, 1f / 127f)
        assertEquals(input.copy(steer = decoded.steer), decoded)
        assertEquals(SkaterNetInput(), SkaterNetInput.decode(ByteArray(0)))
        assertEquals(2, input.encode().size)
    }

    @Test
    fun SkaterNetDemo_RiderCirclesInsideTheShowcasePad() {
        val session = LoopbackPredictionSession(SkaterPredictionModel(config), latencyMs = 120, lossPercent = 0)
        var maxRadius = 0f
        var airborne = false
        repeat(60 * 20) {
            session.step()
            val p = session.serverPlayer?.pos() ?: return@repeat
            maxRadius = maxOf(maxRadius, sqrt(p.x * p.x + p.z * p.z))
            airborne = airborne || SkaterPredictionStep.state(session.serverPlayer.orFail()) == SkateState.AIR
        }
        assertTrue(maxRadius < 3f, "max radius $maxRadius")
        assertTrue(maxRadius > 1f, "max radius $maxRadius")
        assertTrue(airborne)
        session.close()
    }
}

private inline fun <reified T : Component> GameObject.requireComponent(): T =
    requireNotNull(getComponent<T>()) { "$name has no ${T::class.simpleName}" }
