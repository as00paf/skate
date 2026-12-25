package com.pafoid.skate.editor.gizmos

import com.pafoid.skate.editor.commands.objects.TransformCommand
import com.pafoid.skate.editor.imgui.components.TransformEdits
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.InputProvider
import org.joml.Matrix4f
import org.joml.Vector3f

open class Gizmo(
    engine: Engine,
    protected val undoRedoManager: UndoRedoManager
) {
    protected val inputProvider: InputProvider = engine.inputProvider
    protected val sceneManager: SceneManager = engine.sceneManager

    protected var xAxisActive = false
    protected var yAxisActive = false
    protected var zAxisActive = false

    var inUse = false

    var claimsMouse = false
        protected set

    private var snapshots: List<Pair<GameObject, Transform>> = emptyList()

    protected fun handlePressed(): Boolean =
        inputProvider.leftMouseButtonBeginPress() && inputProvider.isInsideViewport()

    protected fun parentWorld(go: GameObject): Matrix4f? = go.parent?.getComponent<Transform>()?.worldMatrix

    protected fun axesOf(transform: Transform, local: Boolean): Array<Vector3f> {
        val axes = GizmoMath.axes(transform.orientation, local)
        val parent = transform.gameObject?.takeIf { local }?.let(::parentWorld)
        if (parent != null) axes.forEach { parent.transformDirection(it).normalize() }
        return axes
    }

    protected fun fromPivot(go: GameObject, start: Transform, pivot: Vector3f): Vector3f {
        val position = Vector3f(start.translation)
        parentWorld(go)?.transformPosition(position)
        return position.sub(pivot)
    }

    protected fun beginSnapshot(targets: List<GameObject>) {
        snapshots = targets.mapNotNull { go -> go.getComponent<Transform>()?.let { go to TransformCommand.snapshot(it) } }
    }

    protected val snapshotTargets: List<Pair<GameObject, Transform>> get() = snapshots

    protected fun commitSnapshot() {
        changedEntries(snapshots).takeIf { it.isNotEmpty() }?.let(TransformEdits::record)
        snapshots = emptyList()
    }

    companion object {
        fun changedEntries(snapshots: List<Pair<GameObject, Transform>>): List<TransformCommand.Entry> =
            snapshots.mapNotNull { (go, old) ->
                val current = go.getComponent<Transform>() ?: return@mapNotNull null
                if (old == current) null else TransformCommand.Entry(go, old, current)
            }
    }
}
