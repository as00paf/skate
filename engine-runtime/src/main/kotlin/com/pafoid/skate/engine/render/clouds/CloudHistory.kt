package com.pafoid.skate.engine.render.clouds

import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RenderTargetDesc
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiRenderTarget
import com.pafoid.skate.engine.render.rhi.SamplerDesc
import com.pafoid.skate.engine.render.rhi.Wrap
import org.joml.Matrix4f
import org.joml.Vector2f
import org.joml.Vector3f
import java.lang.ref.WeakReference
import kotlin.math.abs

/** What the clouds of a frame were drawn with, to find them again in the next one. */
internal class CloudFrame {
    val viewProjection = Matrix4f()
    val cameraPosition = Vector3f()
    val forward = Vector3f(0f, 0f, -1f)
    val wind = Vector2f()
    var time = 0f
    var seed = 0
    var weatherMap = ""
    var altitude = 0f
    var thickness = 0f
    var shapeScale = 0f

    fun set(drawn: CloudUniforms, camera: CameraComponent, clouds: CloudLayerComponent, time: Float) {
        viewProjection.set(drawn.viewProjection)
        cameraPosition.set(drawn.cameraPosition)
        camera.view.positiveZ(forward).negate()
        wind.set(drawn.wind)
        this.time = time
        seed = clouds.seed
        weatherMap = clouds.weatherMap
        altitude = clouds.altitude
        thickness = clouds.thickness
        shapeScale = clouds.shapeScale
    }

    fun set(other: CloudFrame) {
        viewProjection.set(other.viewProjection)
        cameraPosition.set(other.cameraPosition)
        forward.set(other.forward)
        wind.set(other.wind)
        time = other.time
        seed = other.seed
        weatherMap = other.weatherMap
        altitude = other.altitude
        thickness = other.thickness
        shapeScale = other.shapeScale
    }

    /**
     * Whether this frame can reuse the clouds of [previous]: neither the camera nor the time jumped, and the clouds
     * have the same shape. A layer that rises slowly (a weather transition), light, coverage and density may change:
     * the resolve keeps up with them.
     */
    fun continues(previous: CloudFrame): Boolean =
        cameraPosition.distanceSquared(previous.cameraPosition) <= CUT_METRES * CUT_METRES &&
            forward.dot(previous.forward) >= CUT_COSINE &&
            abs(time - previous.time) <= CUT_SECONDS &&
            seed == previous.seed && weatherMap == previous.weatherMap &&
            abs(altitude - previous.altitude) <= CUT_LAYER_METRES &&
            abs(thickness - previous.thickness) <= CUT_LAYER_METRES && shapeScale == previous.shapeScale
}

/** The clouds one camera has gathered over its last frames, in two targets that take turns. */
internal class CloudHistory(private val device: () -> RhiDevice) {
    private var targets: List<RhiRenderTarget> = emptyList()
    private var newest = 0

    /** The last frame resolved into [layer]. */
    val frame = CloudFrame()

    /** Whether [layer] holds clouds the next frame may reuse. */
    var valid = false
        private set

    /** Marches since the history began; picks which texels the next one draws. */
    var marches = 0
        private set

    val layer: RhiRenderTarget get() = targets[newest]
    val next: RhiRenderTarget get() = targets[1 - newest]

    /** Readies the targets at that size and drops clouds that [now] cannot reuse. */
    fun begin(now: CloudFrame, width: Int, height: Int) {
        if (targets.isEmpty()) targets = List(2) { device().createRenderTarget(cloudTargetDesc(width, height)) }
        val resized = layer.width != width || layer.height != height
        if (resized) targets.forEach { it.resize(width, height) }
        if (resized || !valid || !now.continues(frame)) reset()
    }

    fun reset() {
        valid = false
        marches = 0
    }

    /** [next] now holds the clouds of [now]. */
    fun advance(now: CloudFrame) {
        newest = 1 - newest
        frame.set(now)
        valid = true
        marches++
    }

    fun close() {
        targets.forEach { it.close() }
        targets = emptyList()
        reset()
    }
}

/** One [CloudHistory] for each of the [limit] cameras drawn last, so views that take turns do not share one. */
internal class CloudHistories(private val device: () -> RhiDevice, private val limit: Int = 2) {
    private class View(val camera: WeakReference<CameraComponent>, val history: CloudHistory)

    private val views = ArrayList<View>()

    fun of(camera: CameraComponent): CloudHistory {
        val index = views.indexOfFirst { it.camera.get() === camera }
        if (index == views.lastIndex && index >= 0) return views[index].history
        val view = if (index >= 0) views.removeAt(index) else View(WeakReference(camera), CloudHistory(device))
        views += view
        while (views.size > limit) views.removeAt(0).history.close()
        return view.history
    }

    fun close() {
        views.forEach { it.history.close() }
        views.clear()
    }
}

/** Which texel of each 2x2 block a march draws, and where its rays begin. */
internal object CloudJitter {
    const val BLOCK = 2
    const val PHASES = BLOCK * BLOCK
    private const val GOLDEN = 0.618034f

    fun x(march: Int): Int = if (march % PHASES == 1 || march % PHASES == 2) 1 else 0

    fun y(march: Int): Int = march % 2

    /** 0 to 1, spread evenly over the marches that draw one texel, and between the texels of a block. */
    fun start(march: Int): Float {
        val turn = march / PHASES % TURNS
        return (turn * GOLDEN + (march % PHASES).toFloat() / PHASES) % 1f
    }

    private const val TURNS = 64
}

internal fun cloudTargetDesc(width: Int, height: Int) = RenderTargetDesc(
    width, height, colors = listOf(PixelFormat.RGBA16F, PixelFormat.RGBA16F), depth = null,
    colorSampler = SamplerDesc(Filter.LINEAR, Filter.LINEAR, Wrap.CLAMP_TO_EDGE),
)

private const val CUT_METRES = 50f
private const val CUT_LAYER_METRES = 5f
private const val CUT_COSINE = 0.866f
private const val CUT_SECONDS = 1f
