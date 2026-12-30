package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.imgui.EditorToast
import com.pafoid.skate.editor.operations.EditorService
import com.pafoid.skate.editor.operations.EventListeners
import com.pafoid.skate.editor.settings.EditorSettings
import com.pafoid.skate.editor.terrain.TerrainSettingsSave
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneSnapshot
import com.pafoid.skate.engine.events.SceneAction
import java.io.File
import java.util.concurrent.TimeUnit

class SceneAutosave(
    private val engine: Engine,
    private val projects: ProjectManager,
    private val undoRedo: UndoRedoManager,
    private val settings: () -> EditorSettings,
    private val interacting: () -> Boolean,
    clockMs: () -> Long = { TimeUnit.NANOSECONDS.toMillis(System.nanoTime()) },
) : EditorService {
    var mayWrite: (Scene) -> Boolean = { true }

    private val listeners = EventListeners(engine.eventSystem)
    private val sceneManager get() = engine.sceneManager

    private val scenesDir get() = File(projects.currentProject?.getProjectDirectory(), ProjectLayout.SCENES_DIR)
    private val terrainSave = TerrainSettingsSave()
    private val intervalMinutes get() = settings().autorSaveIntervalMinutes.coerceAtLeast(1)

    private val timer = UnsavedTimer(clockMs)
    private val writing = HashSet<Scene>()
    private val settled = HashSet<Scene>()
    private val saved = LinkedHashSet<String>()
    private val failed = LinkedHashSet<String>()
    val isSaving = { scene: Scene -> scene in writing }
    private var preparing: Prepared? = null

    override fun start() {
        listeners.listen<SceneAction.Saved> { settle(it.scene, saved) }
        listeners.listen<SceneAction.SaveFailed> { settle(it.scene, failed) }
        undoRedo.addAppliedListener { preparing = null }
    }

    override fun close() = listeners.close()

    fun update() {
        writing -= settled
        settled.clear()
        val next = if (engine.runtimePlaying) null else nextDue()
        if (next != null) {
            prepare(next)
        } else {
            preparing = null
            if (writing.isEmpty()) report()
        }
    }

    private fun nextDue(): Scene? {
        val dirty = sceneManager.openScenes.filter { it.isDirty && it.prefabSource == null }
        timer.track(dirty)
        if (!settings().autoSaveEnabled || dirty.isEmpty() || interacting()) return null
        val (ready, withoutFile) = timer.due(dirty, intervalMinutes).partition(::ownsItsFile)
        withoutFile.forEach(timer::restart)
        return ready.firstOrNull()
    }

    private fun ownsItsFile(scene: Scene): Boolean {
        val file = scene.sourceFile ?: return false
        return projects.currentProject != null && file.isFile && !sceneManager.isOpenElsewhere(file, scene)
    }

    private fun prepare(scene: Scene) {
        val position = undoRedo.sceneEdits?.bookmark(scene)
        val snapshot = preparing?.takeIf { it.scene === scene && it.position == position }?.snapshot
            ?: sceneManager.snapshotForSave(scene)
        preparing = Prepared(scene, snapshot, position)
        runCatching { if (snapshot.advance(FRAME_BUDGET_MS)) save(scene, snapshot) }
            .onFailure { fail(scene, it.toString()) }
    }

    private fun save(scene: Scene, snapshot: SceneSnapshot) {
        preparing = null
        timer.restart(scene)
        if (!mayWrite(scene)) return
        writing += scene
        val terrainError = runCatching { terrainSave.saveChanged(scene) }.exceptionOrNull()
        val read = sceneManager.saveScene(scene, scenesDir.path, snapshot)
        undoRedo.sceneEdits?.sync()
        if (terrainError != null || !read) fail(scene, terrainError?.toString() ?: "the scene could not be read")
    }

    private fun fail(scene: Scene, error: String) {
        preparing = null
        timer.restart(scene)
        engine.logger.logEditor("Autosave of ${scene.name} failed: $error", LogLevel.ERROR)
        failed += scene.name
        if (scene.isDirty) writing -= scene
        scene.isDirty = true
    }

    private fun settle(scene: Scene, names: MutableSet<String>) {
        if (scene !in writing) return
        settled += scene
        names += scene.name
    }

    private fun report() {
        val strings = engine.stringManager
        if (failed.isNotEmpty()) {
            val names = failed.joinToString()
            EditorToast.show(strings.getString("toast.autosave.failed", names, intervalMinutes), error = true)
        } else if (saved.isNotEmpty()) {
            EditorToast.show(strings.getString("toast.autosave.saved", saved.joinToString()))
        }
        saved.clear()
        failed.clear()
    }
}

private class Prepared(val scene: Scene, val snapshot: SceneSnapshot, val position: SceneBookmark?)

private class UnsavedTimer(private val clockMs: () -> Long) {
    private val since = HashMap<String, Long>()

    fun track(dirty: List<Scene>) {
        since.keys.retainAll(dirty.mapTo(HashSet()) { key(it) })
        dirty.forEach { since.putIfAbsent(key(it), clockMs()) }
    }

    fun due(dirty: List<Scene>, minutes: Int): List<Scene> {
        val latest = clockMs() - TimeUnit.MINUTES.toMillis(minutes.toLong())
        return dirty.filter { scene -> since[key(scene)].let { it != null && it <= latest } }
    }

    fun restart(scene: Scene) {
        since.remove(key(scene))
    }

    private fun key(scene: Scene): String = scene.sourceFile?.path ?: scene.name
}

private const val FRAME_BUDGET_MS = 4L
