package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.animation.cutscene.Cutscene
import com.pafoid.skate.engine.animation.cutscene.CutscenePlayer
import com.pafoid.skate.engine.animation.cutscene.CutsceneSink
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CutsceneComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.CutsceneEvents
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.InputReader
import org.joml.Vector3f
import java.util.IdentityHashMap

/**
 * Drives every [CutsceneComponent] while the scene runs. A cutscene with a camera restores the camera that was active
 * when it started. A paused Play holds the timeline.
 */
class CutsceneSystem(
    private val reader: InputReader?,
    private val events: EventSystem,
    private val activeCamera: () -> CameraComponent?,
    private val switchTo: (CameraComponent, Transform?) -> Unit,
) : System() {

    override val phase = SystemPhase.LATE_UPDATE
    override val runsBefore = listOf(TransformSystem::class)

    private class Run(val player: CutscenePlayer, val previous: CameraComponent?, val previousTransform: Transform?)

    private val components = query(CutsceneComponent::class)
    private val cameras = query(CameraComponent::class)
    private val runs = IdentityHashMap<CutsceneComponent, Run>()

    override fun update(dt: Float) {
        if (!scene.isRunning) {
            components.forEach { go -> go.getComponent<CutsceneComponent>()?.let { reset(it) } }
            runs.clear()
            return
        }
        if (scene.isPaused) return
        components.forEach { go ->
            val c = go.getComponent<CutsceneComponent>()?.takeIf { it.enabled } ?: return@forEach
            if (c.autoPlay && !c.autoPlayed) { c.autoPlayed = true; c.playRequested = true }
            if (c.playRequested) { c.playRequested = false; start(go, c) }
            val run = runs[c] ?: return@forEach
            val skipPressed = c.skipActionId.isNotEmpty() && reader?.wasActionPressed(c.skipActionId) == true
            if (c.skipRequested || skipPressed) run.player.skip()
            c.skipRequested = false
            if (run.player.isPlaying) {
                run.player.update(dt)
                c.time = run.player.time
            }
        }
    }

    private fun transformOf(camera: CameraComponent?): Transform? {
        var found: Transform? = null
        if (camera != null) cameras.forEach { if (it.getComponent<CameraComponent>() === camera) found = it.getComponent<Transform>() }
        return found
    }

    private fun reset(c: CutsceneComponent) {
        c.playing = false
        c.time = 0f
        c.playRequested = false
        c.skipRequested = false
        c.autoPlayed = false
    }

    private fun start(go: GameObject, c: CutsceneComponent) {
        runs[c]?.takeIf { it.player.isPlaying }?.let { return }
        val camera = c.cameraName.takeIf { it.isNotEmpty() }?.let { scene.findFirstByName(it, exclude = go) }
        val cameraComponent = camera?.getComponent<CameraComponent>()
        val cameraTransform = camera?.getComponent<Transform>()
        val previous = activeCamera()
        val previousTransform = transformOf(previous)
        val run = Run(CutscenePlayer(Sink(c, cameraComponent, cameraTransform, previous, previousTransform)), previous, previousTransform)
        runs[c] = run
        c.playing = true
        if (cameraComponent != null) switchTo(cameraComponent, cameraTransform)
        run.player.play(c.cutscene)
    }

    private inner class Sink(
        private val c: CutsceneComponent,
        private val camera: CameraComponent?,
        private val cameraTransform: Transform?,
        private val previous: CameraComponent?,
        private val previousTransform: Transform?,
    ) : CutsceneSink {
        override fun camera(position: Vector3f, rotation: Vector3f, fov: Float) {
            cameraTransform?.translation?.set(position)
            cameraTransform?.rotation?.set(rotation)
            camera?.fov = fov
        }

        override fun playAnimation(objectId: String, clip: String) {
            scene.findFirstByName(objectId)?.getComponent<Animator>()?.play(clip)
        }

        override fun playAudio(objectId: String, clip: String, volume: Float) {
            val audio = scene.findFirstByName(objectId)?.getComponent<AudioComponent>() ?: return
            if (clip.isNotEmpty()) audio.soundFilePath = clip
            audio.volume = volume
            audio.play()
        }

        override fun fireEvent(name: String, payload: String) {
            events.publish(CutsceneEvents.Fired(c.cutscene.name, name, payload))
        }

        override fun finished(cutscene: Cutscene, skipped: Boolean) {
            c.playing = false
            if (camera != null && previous != null && previous !== camera) switchTo(previous, previousTransform)
            events.publish(CutsceneEvents.Finished(cutscene.name, skipped))
        }
    }
}
