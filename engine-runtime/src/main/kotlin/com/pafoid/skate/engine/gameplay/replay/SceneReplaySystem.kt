package com.pafoid.skate.engine.gameplay.replay

import com.pafoid.skate.engine.animation.replay.PoseTrack
import com.pafoid.skate.engine.animation.replay.replayTracksWithPose
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.replay.ReplayPlayback
import com.pafoid.skate.engine.ecs.replay.ReplayRecorder
import com.pafoid.skate.engine.ecs.replay.ReplayTrack
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.replay.EnvironmentTrack
import com.pafoid.skate.engine.render.replay.ParticleTrack
import java.util.Locale
import kotlin.reflect.KClass

/**
 * Records a scene that has an enabled [ReplayComponent]: transforms, spawns and character poses
 * ([replayTracksWithPose]), particles and the environment, the [extraTracks] (the audio system's, so sounds replay)
 * and a [CameraTrack] of the [activeCamera]. The buffer is sized from the component and the project's [options] when a
 * scene loads or the options change, and kept across loads while the size does not change. A scene without the
 * component records nothing and holds no buffer. When a busy scene fills a track's memory and the buffer keeps less
 * than asked, [warn] says so once per recording.
 */
class SceneReplaySystem(
    private val activeCamera: () -> GameObject?,
    private val extraTracks: () -> List<ReplayTrack> = { emptyList() },
    private val warn: (String) -> Unit = {},
    private val options: () -> ReplayOptions = { DEFAULT_OPTIONS },
) : System() {
    override val phase: SystemPhase get() = SystemPhase.LATE_UPDATE
    override val runsAfter: List<KClass<out System>> get() = listOf(TransformSystem::class)
    override val runsInReplay: Boolean get() = false

    /** The recorder of the loaded scene; null when the scene does not record. */
    var recorder: ReplayRecorder? = null
        private set

    private var warned = false
    private var sizedFrom: ReplayOptions? = null

    override fun init(scene: Scene) {
        super.init(scene)
        warned = false
        sizedFrom = options()
        val config = config()
        if (config == null) {
            recorder?.destroy()
            recorder = null
            return
        }
        val settings = config.settings(options())
        val tracks = {
            replayTracksWithPose(settings) + ParticleTrack() + EnvironmentTrack() + extraTracks() +
                CameraTrack(activeCamera)
        }
        val current = recorder?.takeIf { it.settings == settings }
            ?: ReplayRecorder(settings, tracks()).also {
                recorder?.destroy()
                recorder = it
            }
        current.init(scene)
    }

    private fun config() = scene.getComponent<ReplayComponent>()?.takeIf { it.enabled }

    /** New project settings restart the recording only when they change its size. */
    private fun followOptions() {
        val current = options()
        if (current === sizedFrom) return
        sizedFrom = current
        if (config()?.settings(current) != recorder?.settings) init(scene)
    }

    override fun update(dt: Float) {
        followOptions()
        val recorder = recorder ?: return
        recorder.update(dt)
        if (!warned) recorder.limitedBy?.let { reportLimit(recorder, it) }
    }

    private fun reportLimit(recorder: ReplayRecorder, full: ReplayTrack) {
        warned = true
        val raisable = full is PoseTrack && full.limitBytes == recorder.settings.poseMemoryBytes
        val advice = if (raisable) {
            ": raise Character Memory (MB) on the scene's Replay component, now ${recorder.settings.poseMemoryMb}"
        } else {
            ""
        }
        val kept = "%.1f of %.1f s".format(Locale.ROOT, recorder.keptSeconds, recorder.settings.seconds)
        warn("The replay of '${scene.name}' keeps only the last $kept, its ${full.name} memory is full$advice")
    }

    /** A playback of what is recorded, or null when nothing is; assign it to [Scene.replay] to watch it. */
    fun playback(): ReplayPlayback? = recorder?.takeIf { !it.buffer.isEmpty }?.playback()

    override fun destroy() {
        super.destroy()
        recorder?.destroy()
        recorder = null
    }

    private companion object {
        val DEFAULT_OPTIONS = ReplayOptions()
    }
}
