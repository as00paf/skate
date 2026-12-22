package com.pafoid.skate.engine.gameplay.replay

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.replay.ReplayEntities
import com.pafoid.skate.engine.ecs.replay.ReplayTrack
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.capture.ReplayCameraSource
import org.joml.Quaternionf
import org.joml.Vector3f

/** The game camera at one replayed time: world pose and lens. [valid] is false when nothing was recorded. */
class ReplayCameraPose {
    val position = Vector3f()
    val rotation = Quaternionf()
    var fov = 0f
    var nearPlane = 0f
    var farPlane = 0f
    var zoom = 1f
    var orthographic = false
    var orthoSize = 0f
    var valid = false

    /** Puts this lens on [lens]. */
    fun applyLens(lens: CameraComponent) {
        lens.fov = fov
        lens.nearPlane = nearPlane
        lens.farPlane = farPlane
        lens.zoom = zoom
        lens.isOrthographic = orthographic
        lens.orthoSize = orthoSize
    }

    /** Takes the lens of [lens]. */
    fun readLens(lens: CameraComponent) {
        fov = lens.fov
        nearPlane = lens.nearPlane
        farPlane = lens.farPlane
        zoom = lens.zoom
        orthographic = lens.isOrthographic
        orthoSize = lens.orthoSize
    }
}

/**
 * Records the active game camera each frame: its world position and rotation and its lens, so the Game replay camera
 * shows what the player saw, even across a camera switch. [apply] only interpolates into [recorded]; the replay
 * camera system decides what the live camera shows. Entering replay saves the camera the game was showing
 * ([liveCamera]), its local pose and its lens, and leaving restores them.
 */
class CameraTrack(private val activeCamera: () -> GameObject?) : ReplayTrack, ReplayCameraSource {
    override val name: String get() = "camera"

    private var data = FloatArray(0)
    private var has = BooleanArray(0)
    private var frames = 0

    /** The interpolated recording at the last [apply]. */
    val recorded = ReplayCameraPose()

    /** The camera shown when replay mode began; null outside replay mode. */
    var liveCamera: GameObject? = null
        private set

    /** The lens [liveCamera] had when replay mode began. */
    val liveLens = ReplayCameraPose()

    private val liveTranslation = Vector3f()
    private val liveEuler = Vector3f()
    private val liveRotation = Quaternionf()
    private val position = Vector3f()
    private val rotation = Quaternionf()
    private val other = Quaternionf()

    override val memoryBytes: Long get() = data.size * 4L + has.size

    override fun allocate(frames: Int, entities: ReplayEntities) {
        this.frames = frames
        data = FloatArray(frames * STRIDE)
        has = BooleanArray(frames)
    }

    override fun capture(scene: Scene, frame: Long) {
        val slot = slot(frame)
        val go = activeCamera()
        val transform = go?.getComponent<Transform>()
        val lens = go?.getComponent<CameraComponent>()
        if (transform == null || lens == null) {
            has[slot] = false
            return
        }
        transform.worldMatrix.getTranslation(position)
        transform.worldMatrix.getUnnormalizedRotation(rotation).normalize()
        val base = slot * STRIDE
        data[base] = position.x
        data[base + 1] = position.y
        data[base + 2] = position.z
        data[base + 3] = rotation.x
        data[base + 4] = rotation.y
        data[base + 5] = rotation.z
        data[base + 6] = rotation.w
        data[base + 7] = lens.fov
        data[base + 8] = lens.nearPlane
        data[base + 9] = lens.farPlane
        data[base + 10] = lens.zoom
        data[base + 11] = lens.orthoSize
        data[base + 12] = if (lens.isOrthographic) 1f else 0f
        has[slot] = true
    }

    override fun apply(scene: Scene, a: Long, b: Long, alpha: Float) {
        val sa = slot(a)
        val sb = slot(b)
        val hasA = has[sa]
        val hasB = has[sb]
        recorded.valid = hasA || hasB
        if (!recorded.valid) return
        val from = (if (hasA) sa else sb) * STRIDE
        val to = (if (hasB) sb else sa) * STRIDE
        val t = alpha.coerceIn(0f, 1f)
        recorded.position.set(lerp(from, to, 0, t), lerp(from, to, 1, t), lerp(from, to, 2, t))
        rotation.set(data[from + 3], data[from + 4], data[from + 5], data[from + 6])
        other.set(data[to + 3], data[to + 4], data[to + 5], data[to + 6])
        rotation.slerp(other, t, recorded.rotation)
        recorded.fov = lerp(from, to, 7, t)
        recorded.nearPlane = lerp(from, to, 8, t)
        recorded.farPlane = lerp(from, to, 9, t)
        recorded.zoom = lerp(from, to, 10, t)
        recorded.orthoSize = lerp(from, to, 11, t)
        recorded.orthographic = data[(if (t < 0.5f) from else to) + 12] > 0.5f
    }

    /** The recorded camera, with the field-of-view fitting of the live one (which is not recorded). */
    override fun aim(lens: CameraComponent, position: Vector3f, rotation: Quaternionf): Boolean {
        if (!recorded.valid) return false
        recorded.applyLens(lens)
        liveCamera?.getComponent<CameraComponent>()?.let {
            lens.fovAxis = it.fovAxis
            lens.referenceAspect = it.referenceAspect
        }
        position.set(recorded.position)
        rotation.set(recorded.rotation)
        return true
    }

    override fun enterReplay(scene: Scene) {
        val go = activeCamera()
        val transform = go?.getComponent<Transform>()
        val lens = go?.getComponent<CameraComponent>()
        if (transform == null || lens == null) {
            liveCamera = null
            return
        }
        liveCamera = go
        liveTranslation.set(transform.translation)
        liveEuler.set(transform.rotation)
        liveRotation.set(transform.orientation)
        liveLens.readLens(lens)
        recorded.valid = false
    }

    override fun exitReplay(scene: Scene) {
        val go = liveCamera ?: return
        liveCamera = null
        go.getComponent<Transform>()?.let { transform ->
            transform.translation.set(liveTranslation)
            transform.setOrientation(liveRotation, liveEuler)
        }
        go.getComponent<CameraComponent>()?.let(liveLens::applyLens)
    }

    override fun clear() {
        has.fill(false)
        recorded.valid = false
    }

    private fun lerp(from: Int, to: Int, field: Int, t: Float): Float =
        data[from + field] + (data[to + field] - data[from + field]) * t

    private fun slot(frame: Long): Int = (frame % frames).toInt()
}

private const val STRIDE = 13
