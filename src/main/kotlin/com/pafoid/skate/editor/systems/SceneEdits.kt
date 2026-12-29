package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.events.SceneAction
import java.util.WeakHashMap

@Suppress("TooManyFunctions")
class SceneEdits(private val sceneManager: SceneManager, events: EventSystem) {
    private val states = WeakHashMap<Scene, SceneState>()
    private val steps = WeakHashMap<Command, List<SceneStep>>()
    private val commandScenes = CommandScenes { openScenes }
    private val openScenes: List<Scene> get() = sceneManager.openScenes.toList()
    private var lastStep = 0L

    init {
        events.subscribe<SceneAction.Saved> { onSaved(it.scene) }
        events.subscribe<SceneAction.SaveFailed> { onSaveFailed(it.scene) }
    }

    @Synchronized
    fun sync() = openScenes.forEach { scene ->
        val state = stateOf(scene)
        when {
            scene.isDirty && !state.unsaved -> state.changedOutsideHistory()
            !scene.isDirty && state.unsaved -> state.saveStarted()
        }
    }

    @Synchronized
    fun executed(command: Command) {
        val marked = openScenes.filter { it.isDirty && !stateOf(it).unsaved }
        steps[command] = (commandScenes.editedBy(command) + marked).map { scene ->
            val state = stateOf(scene)
            SceneStep(state, before = state.position.step, after = ++lastStep)
        }
        move(command) { it.after }
    }

    @Synchronized
    fun undone(command: Command) = move(command) { it.before }

    @Synchronized
    fun redone(command: Command) = move(command) { it.after }

    private fun move(command: Command, target: (SceneStep) -> Long) {
        val moved = steps[command].orEmpty()
        moved.forEach { it.state.position = it.state.position.copy(step = target(it)) }
        showUnsaved(moved.map { it.state })
        sync()
    }

    @Synchronized
    fun changedOutsideHistory(scene: Scene) {
        val state = stateOf(scene)
        state.changedOutsideHistory()
        showUnsaved(listOf(state))
    }

    @Synchronized
    internal fun bookmark(scene: Scene): SceneBookmark {
        sync()
        return stateOf(scene).let { SceneBookmark(it, it.position) }
    }

    @Synchronized
    internal fun restore(bookmark: SceneBookmark, scene: Scene) {
        bookmark.state.position = bookmark.position
        states[scene] = bookmark.state
        scene.isDirty = bookmark.state.unsaved
    }

    @Synchronized
    fun reloaded(before: Scene, scene: Scene) {
        val state = stateOf(before)
        state.reloaded()
        states[scene] = state
        sync()
    }

    @Synchronized
    private fun onSaved(scene: Scene) {
        sync()
        stateOf(scene).saveFinished()
        scene.prefabSource?.let { prefab ->
            sceneManager.prefabInstancesOf(prefab.id).mapNotNull(::sceneOf).distinct().forEach(::changedOutsideHistory)
        }
    }

    @Synchronized
    private fun onSaveFailed(scene: Scene) {
        val state = stateOf(scene)
        state.saveFailed()
        showUnsaved(listOf(state))
    }

    private fun showUnsaved(changed: List<SceneState>) = openScenes.forEach { scene ->
        val state = stateOf(scene)
        if (state in changed) scene.isDirty = state.unsaved
    }

    private fun stateOf(scene: Scene): SceneState = states.getOrPut(scene) { SceneState(unsaved = scene.isDirty) }
}

internal data class SceneBookmark(val state: SceneState, val position: ScenePosition)

private class SceneStep(val state: SceneState, val before: Long, val after: Long)

internal data class ScenePosition(val step: Long = 0, val outsideChanges: Long = 0)

internal class SceneState(unsaved: Boolean) {
    var position = ScenePosition()
    private var onDisk: ScenePosition? = position.takeUnless { unsaved }
    private val beingSaved = ArrayDeque<ScenePosition>()

    val unsaved: Boolean get() = position != (beingSaved.lastOrNull() ?: onDisk)

    fun changedOutsideHistory() {
        position = position.copy(outsideChanges = position.outsideChanges + 1)
    }

    fun reloaded() {
        changedOutsideHistory()
        beingSaved.clear()
        onDisk = position
    }

    fun saveStarted() {
        beingSaved += position
    }

    fun saveFinished() {
        beingSaved.removeFirstOrNull()?.let { onDisk = it }
    }

    fun saveFailed() {
        if (beingSaved.removeFirstOrNull() == null) onDisk = null
    }
}
