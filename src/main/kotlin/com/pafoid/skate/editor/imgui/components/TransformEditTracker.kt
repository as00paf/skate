package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.TransformCommand
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Transform

class TransformEditTracker {
    private var target: GameObject? = null
    private var start: Transform? = null
    private var edited = Transform()
    private val frameStart = Transform()

    fun beforeDraw(transform: Transform) {
        frameStart.copyFrom(transform)
    }

    fun afterDraw(gameObject: GameObject, transform: Transform, interacting: Boolean): List<TransformCommand.Entry> {
        val finished = mutableListOf<TransformCommand.Entry>()
        val pendingTarget = target
        if (pendingTarget != null && pendingTarget !== gameObject) flush()?.let(finished::add)

        if (start == null && frameStart != transform) {
            target = gameObject
            start = TransformCommand.snapshot(frameStart)
            edited = TransformCommand.snapshot(frameStart)
        }
        if (start != null) TransformCommand.copyChangedAxes(frameStart, transform, edited)
        if (start != null && !interacting) flush()?.let(finished::add)
        return finished
    }

    private fun flush(): TransformCommand.Entry? {
        val go = target
        val old = start
        target = null
        start = null
        val current = go?.components?.filterIsInstance<Transform>()?.firstOrNull() ?: return null
        if (old == null || old == current) return null
        return TransformCommand.Entry(go, old, current, edited)
    }
}
