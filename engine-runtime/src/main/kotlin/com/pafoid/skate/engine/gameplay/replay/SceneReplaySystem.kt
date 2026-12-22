package com.pafoid.skate.engine.gameplay.replay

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
import kotlin.reflect.KClass

/**
 * Records a scene that has an enabled [ReplayComponent]: transforms, spawns and character poses
 * ([replayTracksWithPose]), particles and the environment, the [extraTracks] (the audio system's, so sounds replay)
 * and a [CameraTrack] of the [activeCamera]. The buffer is sized from the component when a scene loads, and kept across
 * loads while the size does not change. A scene without the component records nothing and holds no buffer.
 */
class SceneReplaySystem(
    private val activeCamera: () -> GameObject?,
    private val extraTracks: () -> List<ReplayTrack> = { emptyList() },
) : System() {
    override val phase: SystemPhase get() = SystemPhase.LATE_UPDATE
    override val runsAfter: List<KClass<out System>> get() = listOf(TransformSystem::class)
    override val runsInReplay: Boolean get() = false

    /** The recorder of the loaded scene; null when the scene does not record. */
    var recorder: ReplayRecorder? = null
        private set

    override fun init(scene: Scene) {
        super.init(scene)
        val config = scene.getComponent<ReplayComponent>()?.takeIf { it.enabled }
        if (config == null) {
            recorder?.destroy()
            recorder = null
            return
        }
        val settings = config.settings()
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

    override fun update(dt: Float) {
        recorder?.update(dt)
    }

    /** A playback of what is recorded, or null when nothing is; assign it to [Scene.replay] to watch it. */
    fun playback(): ReplayPlayback? = recorder?.takeIf { !it.buffer.isEmpty }?.playback()

    override fun destroy() {
        super.destroy()
        recorder?.destroy()
        recorder = null
    }
}
