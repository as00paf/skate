package com.pafoid.skate.engine.animation.cutscene

import org.joml.Quaternionf
import org.joml.Vector3f

class CutscenePlayer(private val sink: CutsceneSink) {
    private class Pending(val order: Int, val key: CutsceneKey)

    private var cutscene: Cutscene? = null
    private var pending: List<Pending> = emptyList()
    private var next = 0
    private var cameraKeys: List<CutsceneKey.Camera> = emptyList()

    var time = 0f
        private set

    val isPlaying: Boolean get() = cutscene != null

    fun play(cutscene: Cutscene) {
        this.cutscene = cutscene
        time = 0f
        next = 0
        val ordered = cutscene.tracks.flatMapIndexed { track, t -> t.sortedKeys.map { Pending(track, it) } }
        pending = ordered.sortedWith(compareBy<Pending> { it.key.time }.thenBy { it.order })
        cameraKeys = pending.map { it.key }.filterIsInstance<CutsceneKey.Camera>()
        fireDue()
        applyCamera()
        if (cutscene.duration <= 0f) finish(skipped = false)
    }

    fun update(dt: Float) {
        val current = cutscene ?: return
        time = minOf(time + dt, current.duration)
        fireDue()
        applyCamera()
        if (time >= current.duration) finish(skipped = false)
    }

    fun skip(): Boolean {
        val current = cutscene ?: return false
        if (!current.skippable) return false
        time = current.duration
        while (next < pending.size) {
            val key = pending[next++].key
            if (!key.skippable) fire(key)
        }
        if (cameraKeys.isNotEmpty()) {
            val last = cameraKeys.last()
            sink.camera(last.position, last.rotation, last.fov)
        }
        finish(skipped = true)
        return true
    }

    private fun fireDue() {
        while (next < pending.size && pending[next].key.time <= time) fire(pending[next++].key)
    }

    private fun fire(key: CutsceneKey) {
        when (key) {
            is CutsceneKey.Animation -> sink.playAnimation(key.objectId, key.clip)
            is CutsceneKey.Audio -> sink.playAudio(key.objectId, key.clip, key.volume)
            is CutsceneKey.Event -> sink.fireEvent(key.name, key.payload)
            is CutsceneKey.Camera -> Unit
        }
    }

    private fun applyCamera() {
        if (cameraKeys.isEmpty()) return
        val after = cameraKeys.indexOfFirst { it.time > time }
        when {
            after == 0 -> cameraKeys.first().let { sink.camera(it.position, it.rotation, it.fov) }
            after < 0 -> cameraKeys.last().let { sink.camera(it.position, it.rotation, it.fov) }
            else -> {
                val a = cameraKeys[after - 1]
                val b = cameraKeys[after]
                val t = (time - a.time) / (b.time - a.time)
                sink.camera(
                    Vector3f(a.position).lerp(b.position, t),
                    Quaternionf(a.rotation).slerp(b.rotation, t),
                    a.fov + (b.fov - a.fov) * t,
                )
            }
        }
    }

    private fun finish(skipped: Boolean) {
        val done = cutscene ?: return
        cutscene = null
        sink.finished(done, skipped)
    }
}
