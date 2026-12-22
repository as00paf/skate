package com.pafoid.skate.engine.gameplay.replay

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.replay.ReplayPlayback
import com.pafoid.skate.engine.ecs.systems.CameraCycleSystem
import com.pafoid.skate.engine.ecs.systems.FollowCameraSystem
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.camera.CameraSettings
import com.pafoid.skate.engine.gameplay.camera.FollowCameraSettings
import com.pafoid.skate.engine.getAllComponents
import com.pafoid.skate.engine.getComponent
import org.joml.Quaternionf
import kotlin.reflect.KClass

/**
 * Moves the game camera in replay mode: the camera the game was showing when the replay began films the replay
 * through the current [mode]. Game shows the recorded camera ([CameraTrack]); Follow, Orbit and Free film the
 * replay's target or fly freely with [input]. The mode starts at the scene's [ReplayComponent.camera] each time a
 * replay begins, and [ReplayActions.CYCLE] or [select] switches it while the replay plays. Leaving the replay
 * restores the camera ([CameraTrack.exitReplay]). [ReplayActions.TOGGLE] enters the replay of [recording] during Play,
 * and leaves it.
 */
class ReplayCameraSystem(
    private val input: ReplayCameraInputSource? = null,
    private val recording: () -> ReplayPlayback? = { null },
    private val playerSettings: () -> CameraSettings = { FollowCameraSettings.current },
) : System() {
    override val phase: SystemPhase get() = SystemPhase.LATE_UPDATE
    override val runsAfter: List<KClass<out System>> get() = listOf(FollowCameraSystem::class, CameraCycleSystem::class)
    override val runsBefore: List<KClass<out System>> get() = listOf(TransformSystem::class)
    override val runsInReplay: Boolean get() = true

    /** The camera filming the replay; switching it starts the new mode from where the camera is. */
    var mode: ReplayCameraMode = ReplayCameraMode.GAME
        private set

    val state = ReplayCameraState()

    /** False: the player's input leaves the camera alone (a menu page over the replay, a video export). */
    var acceptsInput = true

    private val frameInput = ReplayCameraInput()
    private val rotation = Quaternionf()
    private var playing: ReplayPlayback? = null
    private var target: GameObject? = null

    /** Switches to [mode]; the new camera starts from the current view. */
    fun select(mode: ReplayCameraMode) {
        if (mode == this.mode) return
        this.mode = mode
        state.initialized = false
    }

    fun cycle() = select(mode.next())

    /** After a jump in time: the Follow camera stands behind its target at once instead of gliding there. */
    fun cut() {
        if (mode == ReplayCameraMode.FOLLOW) state.initialized = false
    }

    override fun init(scene: Scene) {
        super.init(scene)
        playing = null
        target = null
    }

    override fun update(dt: Float) {
        frameInput.clear()
        input?.takeIf { acceptsInput }?.read(frameInput)
        val playback = scene.replay
        when {
            frameInput.toggle -> scene.replay = if (playback == null) recording() else null
            playback == null -> playing = null
            else -> playback.buffer.tracks.firstNotNullOfOrNull { it as? CameraTrack }
                ?.let { track -> replay(playback, track, dt) }
        }
    }

    private fun replay(playback: ReplayPlayback, track: CameraTrack, dt: Float) {
        val camera = track.liveCamera ?: return
        val tuning = scene.getComponent<ReplayComponent>() ?: DEFAULT_TUNING
        if (playing !== playback) {
            playing = playback
            mode = tuning.camera
            state.initialized = false
            target = findTarget(scene, tuning)
        }
        if (frameInput.cycle) cycle()
        film(camera, track, ReplayCameraTuning(tuning, playerSettings()), dt)
    }

    private fun film(camera: GameObject, track: CameraTrack, tuning: ReplayCameraTuning, dt: Float) {
        if (mode == ReplayCameraMode.GAME) return filmRecorded(camera, track)
        camera.getComponent<CameraComponent>()?.let(track.liveLens::applyLens)
        if (!state.initialized) ReplayCameraRig.startFrom(state, camera.worldPosition, camera.worldRotation)
        val followed = target
        val moved = when {
            mode == ReplayCameraMode.FREE -> true.also { ReplayCameraRig.free(state, tuning, frameInput, dt) }
            followed == null -> false
            mode == ReplayCameraMode.FOLLOW -> true.also {
                val yaw = MotionMath.yawOfRotation(followed.worldRotation)
                ReplayCameraRig.follow(state, tuning, followed.worldPosition, yaw, dt)
            }
            else -> true.also { ReplayCameraRig.orbit(state, tuning, followed.worldPosition, frameInput, dt) }
        }
        if (moved) camera.setWorldPose(state.position, state.rotation(rotation))
    }

    private fun filmRecorded(camera: GameObject, track: CameraTrack) {
        state.initialized = false
        val recorded = track.recorded
        if (!recorded.valid) return
        camera.getComponent<CameraComponent>()?.let(recorded::applyLens)
        camera.setWorldPose(recorded.position, recorded.rotation)
    }

    private fun findTarget(scene: Scene, tuning: ReplayComponent): GameObject? {
        val follow = scene.getAllComponents<FollowCameraComponent>()
            .firstOrNull { it.enabled && it.targetName.isNotBlank() }
        return tuning.targetName.takeIf { it.isNotBlank() }?.let(scene::findFirstByName)
            ?: follow?.let { scene.findFirstByName(it.targetName) }
            ?: scene.getAllComponents<PlayerController>().firstOrNull()?.gameObject
    }
}

private val DEFAULT_TUNING = ReplayComponent()
