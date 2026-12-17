package com.pafoid.skate.engine.net

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.GameObjectRef
import com.pafoid.skate.engine.ecs.components.Range
import com.pafoid.skate.engine.ecs.components.Readout
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.getComponent
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Vector3f
import org.joml.Vector3fc
import java.util.Random
import kotlin.jvm.Transient as JvmTransient

/**
 * A server and two clients in one process over an [InMemoryNetwork] with simulated [latencyMs] (one way) and
 * [lossPercent] packet loss. The first client owns the player and predicts it with [model]; the second only
 * interpolates it, the way every other player sees it. No sockets, no physics: everything runs in [step].
 */
class LoopbackPredictionSession(
    private val model: PredictionModel,
    val latencyMs: Int,
    val lossPercent: Int,
    val config: NetConfig = NetSettings.config,
    seed: Long = 1L,
) {
    private val net = InMemoryNetwork()
    private val dt = 1f / config.tickRate
    private val stepMs = 1000.0 / config.tickRate
    private var clockMs = 0.0
    private var tick = 0
    private var pendingSeconds = 0.0

    val server = ReplicationServer(net.createTransport(), config = config)
    val predicting = client(model.step)
    val observing = client(null)

    /** The authoritative player (server side), or null until the predicting client has joined. */
    var serverPlayer: GameObject? = null
        private set

    /** Sequence number of the last input the predicting client sent (0 before its player spawned). */
    var lastInputSeq = 0
        private set

    val predictedPlayer: GameObject? get() = predicting.gameObject(predicting.predictedNetId)

    val interpolatedPlayer: GameObject? get() = serverPlayer?.getComponent<NetworkIdentity>()?.netId?.let(observing::gameObject)

    init {
        val random = Random(seed)
        net.latencyMs = latencyMs.coerceAtLeast(0).toLong()
        net.dropFilter = { _, _, _ -> lossPercent > 0 && random.nextInt(100) < lossPercent }
        server.start(PORT)
        server.onClientJoined = { clientId, _ -> if (serverPlayer == null) serverPlayer = server.run { newPlayer().also { spawn(it, PLAYER_PREFAB, clientId) } } }
        predicting.connect("loopback", PORT, "predicting")
        observing.connect("loopback", PORT, "observing")
    }

    private fun client(step: PredictionStep?) = ReplicationClient(
        net.createTransport(), config = config, spawner = { _, _, _ -> newPlayer() }, prediction = step,
    )

    private fun newPlayer() = GameObject(PLAYER_PREFAB).also {
        it.addComponent(Transform())
        it.addComponent(NetState())
        model.prepare(it)
    }

    /**
     * Runs as many [step]s as [seconds] of game time cover at the config's tick rate, carrying the remainder, so the
     * demo keeps real time whatever the physics rate and the tick rate. Returns the number of ticks run.
     */
    fun advance(seconds: Float): Int {
        pendingSeconds += seconds
        val tickSeconds = 1.0 / config.tickRate
        var ticks = 0
        // The epsilon keeps equal rates at exactly one tick per call despite float rounding of the frame time
        while (pendingSeconds >= tickSeconds - TICK_EPSILON_SECONDS) {
            step()
            pendingSeconds -= tickSeconds
            ticks++
        }
        return ticks
    }

    /** One fixed network tick: clients send input, the server applies it with the model's step and snapshots. */
    fun step() {
        clockMs += stepMs
        net.nowMs = clockMs.toLong()
        predicting.poll(net.nowMs)
        observing.poll(net.nowMs)
        predictedPlayer?.let { lastInputSeq = predicting.sendInput(model.demoInput(it, tick)) }
        server.poll(net.nowMs)
        server.processInputs { clientId, payload -> server.ownedBy(clientId).forEach { model.step.step(it, payload, dt) } }
        server.tick()
        predicting.poll(net.nowMs); predicting.update(dt)
        observing.poll(net.nowMs); observing.update(dt)
        tick++
    }

    fun close() {
        predicting.disconnect()
        observing.disconnect()
        server.stop()
    }
}

private const val PORT = 40000
private const val TICK_EPSILON_SECONDS = 1e-6
private const val PLAYER_PREFAB = "player"

/**
 * Test bench for client-side prediction: in Play, runs a [LoopbackPredictionSession] with model [modelId] and mirrors
 * the server, predicted and interpolated views of the player onto scene objects placed relative to this object.
 * Changing [latencyMs], [lossPercent] or the project's [NetSettings] in Play restarts the session.
 * The session (a whole simulated server and two clients) runs only while the camera is within [activeRadius] of this
 * object, so a single-player scene that only shows the demo pays nothing elsewhere.
 */
@Serializable
class LoopbackPredictionComponent(
    @PredictionModelRef var modelId: String = "",
    /** One-way simulated latency in milliseconds (round trip is twice this); bounds are [MAX_LOOPBACK_LATENCY_MS]. */
    @Range(min = 0.0, max = 1000.0) var latencyMs: Int = 120,
    /** Share of datagrams dropped, 0..[MAX_LOOPBACK_LOSS_PERCENT]. */
    @Range(min = 0.0, max = 90.0) var lossPercent: Int = 0,
    /** Names of the scene objects that mirror the three views; empty hides that view. */
    @GameObjectRef var serverView: String = "",
    @GameObjectRef var predictedView: String = "",
    @GameObjectRef var interpolatedView: String = "",
) : Component() {
    /** Meters from the camera within which the session runs; farther away it stops. 0 runs it at any distance. */
    @Range(min = 0.0, max = 1000.0)
    var activeRadius: Float = DEFAULT_LOOPBACK_ACTIVE_RADIUS

    @Transient @JvmTransient var session: LoopbackPredictionSession? = null

    /** Live readouts (inspector): meters from the prediction to the server state, and from the interpolated copy to it. */
    @Transient @Readout var predictionError = 0f
    @Transient @Readout var interpolationLag = 0f
}

/**
 * Drives every [LoopbackPredictionComponent] while the scene runs; sessions stop with the scene. [viewerPosition] is
 * where the scene is seen from (the active camera); a demo farther than its [LoopbackPredictionComponent.activeRadius]
 * stops its session. Null (the default, for headless runs) runs every demo whatever the distance.
 */
class LoopbackPredictionSystem(
    private val viewerPosition: () -> Vector3fc? = { null },
) : System() {
    override val phase: SystemPhase get() = SystemPhase.FIXED_UPDATE

    private val demos = query(LoopbackPredictionComponent::class, Transform::class)
    private val anchorPosition = Vector3f()

    override fun fixedUpdate(fixedDt: Float) {
        if (demos.entities.isEmpty()) return
        val viewer = viewerPosition()
        for (go in demos.entities) {
            val demo = go.getComponent<LoopbackPredictionComponent>() ?: continue
            if (!scene.isRunning || !inRange(go, demo, viewer)) { stop(demo); continue }
            val session = sessionFor(demo) ?: continue
            if (session.advance(fixedDt) > 0) show(go, demo, session)
        }
    }

    private fun sessionFor(demo: LoopbackPredictionComponent): LoopbackPredictionSession? {
        val latency = demo.latencyMs.coerceIn(0, MAX_LOOPBACK_LATENCY_MS)
        val loss = demo.lossPercent.coerceIn(0, MAX_LOOPBACK_LOSS_PERCENT)
        val config = NetSettings.config
        demo.session?.let { if (it.latencyMs == latency && it.lossPercent == loss && it.config == config) return it }
        stop(demo)
        val model = PredictionModels[demo.modelId] ?: return null
        return LoopbackPredictionSession(model, latency, loss, config).also { demo.session = it }
    }

    private fun inRange(go: GameObject, demo: LoopbackPredictionComponent, viewer: Vector3fc?): Boolean {
        val radius = demo.activeRadius
        val transform = go.getComponent<Transform>()
        if (viewer == null || radius <= 0f || transform == null) return true
        return transform.worldMatrix.getTranslation(anchorPosition).distanceSquared(viewer) <= radius * radius
    }

    private fun stop(demo: LoopbackPredictionComponent) {
        demo.session?.close() ?: return
        demo.session = null
        demo.predictionError = 0f
        demo.interpolationLag = 0f
    }

    private fun show(anchor: GameObject, demo: LoopbackPredictionComponent, session: LoopbackPredictionSession) {
        val origin = anchor.getComponent<Transform>()!!.translation
        val server = session.serverPlayer?.getComponent<Transform>() ?: return
        val predicted = session.predictedPlayer?.getComponent<Transform>()
        val interpolated = session.interpolatedPlayer?.getComponent<Transform>()
        mirror(demo.serverView, server, origin)
        predicted?.let { mirror(demo.predictedView, it, origin) }
        interpolated?.let { mirror(demo.interpolatedView, it, origin) }
        demo.predictionError = predicted?.translation?.distance(server.translation) ?: 0f
        demo.interpolationLag = interpolated?.translation?.distance(server.translation) ?: 0f
    }

    private fun mirror(name: String, from: Transform, origin: org.joml.Vector3f) {
        if (name.isEmpty()) return
        val target = scene.findFirstByName(name)?.getComponent<Transform>() ?: return
        target.translation.set(from.translation).add(origin)
        target.rotation.set(from.rotation)
    }

    override fun destroy() {
        demos.entities.forEach { it.getComponent<LoopbackPredictionComponent>()?.let(::stop) }
        super.destroy()
    }
}

const val MAX_LOOPBACK_LATENCY_MS = 1000
const val MAX_LOOPBACK_LOSS_PERCENT = 90
const val DEFAULT_LOOPBACK_ACTIVE_RADIUS = 25f
