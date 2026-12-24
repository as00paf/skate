package com.pafoid.skate.editor.systems

import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.input.ActionRecording
import com.pafoid.skate.engine.input.InputActionRecorder
import com.pafoid.skate.engine.input.TimelineClock
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

class PlayInputRecorder(
    private val systems: () -> SystemManager,
    private val isPlaying: () -> Boolean,
    private val now: () -> LocalDateTime = LocalDateTime::now,
) {
    private class Take(val scene: String, val recording: ActionRecording, val system: RecordingSystem)

    private var take: Take? = null

    val isRecording: Boolean get() = take != null

    val recorder: InputActionRecorder? get() = take?.recording?.recorder

    fun start(scene: String): Boolean {
        if (take == null) {
            val manager = systems()
            manager.getSystem<InputSystem>()?.let { input ->
                val recording = ActionRecording(input.actionMap).also { it.start() }
                val system = RecordingSystem(input, recording, isPlaying)
                manager.addSystem(system)
                take = Take(scene, recording, system)
            }
        }
        return take != null
    }

    fun stop(projectDir: File?): File? {
        val ended = take ?: return null
        take = null
        systems().removeSystem(ended.system)
        val recorder = ended.recording.stop()?.takeIf { it.frame > 0 }
        return if (recorder == null || projectDir == null) {
            null
        } else {
            takeFile(projectDir, ended.scene, now()).also { file ->
                file.parentFile.mkdirs()
                file.writeText(recorder.toTimeline(TimelineClock.SECONDS).toJsonl())
            }
        }
    }

    private class RecordingSystem(
        private val input: InputSystem,
        private val recording: ActionRecording,
        private val isPlaying: () -> Boolean,
    ) : System() {
        override val phase: SystemPhase get() = SystemPhase.PRE_UPDATE

        override val runsInEditMode: Boolean get() = true

        override val runsAfter = listOf(InputSystem::class)
        override val displayName: String get() = "Play input recorder"

        override fun update(dt: Float) {
            if (isPlaying()) recording.frame(dt, input.reader)
        }
    }

    companion object {
        const val DIR = "Captures/input"
        private val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")

        fun takeFile(projectDir: File, scene: String, time: LocalDateTime): File {
            val safe = scene.replace(Regex("""[^A-Za-z0-9._-]"""), "_").ifEmpty { "scene" }
            val base = "$safe-${time.format(STAMP)}"
            return generateSequence(1) { it + 1 }
                .map { File(projectDir, "$DIR/" + (if (it == 1) base else "$base-$it") + ".jsonl") }
                .first { !it.exists() }
        }
    }
}
