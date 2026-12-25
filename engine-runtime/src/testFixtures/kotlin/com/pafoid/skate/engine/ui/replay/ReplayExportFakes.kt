package com.pafoid.skate.engine.ui.replay

import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.replay.ReplayBuffer
import com.pafoid.skate.engine.ecs.replay.ReplayPlayback
import com.pafoid.skate.engine.render.replay.ReplayExportRequest
import com.pafoid.skate.engine.render.video.VideoEncoder
import com.pafoid.skate.engine.render.video.VideoPreset
import com.pafoid.skate.engine.render.video.VideoSpec
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.AbstractExecutorService
import java.util.concurrent.TimeUnit

fun recording(seconds: Double, from: Double = 0.0): ReplayPlayback {
    val buffer = ReplayBuffer(1000, emptyList())
    val scene = Scene("recorded")
    for (frame in 0..(seconds * 30).toInt()) buffer.record(scene, from + frame / 30.0)
    return ReplayPlayback(buffer)
}

class DirectDisk : AbstractExecutorService() {
    var held = false
    private val waiting = ArrayDeque<Runnable>()
    private var down = false

    override fun execute(command: Runnable) {
        if (held) waiting += command else command.run()
    }

    fun runAll() {
        held = false
        while (waiting.isNotEmpty()) waiting.removeFirst().run()
    }

    override fun shutdown() {
        down = true
        runAll()
    }

    override fun shutdownNow(): List<Runnable> = waiting.toList()

    override fun isShutdown() = down

    override fun isTerminated() = down

    override fun awaitTermination(timeout: Long, unit: TimeUnit) = true
}

class FakePasses(private val slices: Int = 3) : ReplayVideoPasses {
    override var isAvailable = true
    var hasSound = true
    var onStep: (ReplayPass) -> Unit = {}
    val requests = ArrayList<ReplayExportRequest>()

    val frames = ArrayList<Int>()
    val passes = ArrayList<Pass>()

    inner class Pass(val file: File) : ReplayPass {
        private var done = 0
        var cancelled = false
            private set

        init {
            file.writeText("begun")
        }

        override val progress: Float get() = done.toFloat() / slices

        override fun step(budgetMillis: Long): Boolean {
            onStep(this)
            file.appendText("slice")
            done++
            return done < slices
        }

        override fun cancel() {
            cancelled = true
            file.delete()
        }
    }

    var estimate = 10_000_000L
    var encoderFailure: Exception? = null

    override fun encoder(): VideoEncoder = object : VideoEncoder {
        init {
            encoderFailure?.let { throw it }
        }

        override val fileExtension = "avi"
        override fun estimatedBytes(preset: VideoPreset, frames: Int) = estimate
        override fun open(spec: VideoSpec) = Unit
        override fun writeFrame(frame: ByteBuffer) = Unit
        override fun finish() = Unit
        override fun cancel() = Unit
    }

    override fun sound(request: ReplayExportRequest, wav: File): ReplayPass? =
        if (hasSound) Pass(wav).also(passes::add) else null

    override fun video(request: ReplayExportRequest, encoder: VideoEncoder): ReplayPass {
        requests += request
        frames += request.frames
        return Pass(request.video.file).also(passes::add)
    }
}
