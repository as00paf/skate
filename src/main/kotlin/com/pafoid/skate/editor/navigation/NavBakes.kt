package com.pafoid.skate.editor.navigation

import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.navigation.NavAssets
import com.pafoid.skate.engine.assets.navigation.NavFormat
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.project.ReferenceResolver
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.NavigationComponent
import com.pafoid.skate.engine.gameplay.navigation.NavGrid
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import java.io.File
import java.lang.reflect.Field
import java.util.IdentityHashMap

/**
 * The editor's navigation bakes (EDT-167): the Navigation inspector's Bake button starts one with [start]; the editor
 * calls [update] every frame, which answers the bakes' physics queries within a few milliseconds and finishes the
 * bakes that are done:
 * - the grid is saved as a `.nav` asset beside the scene (`Scenes/<scene>.nav`, or the file the component already
 *   names);
 * - the component gets the grid at once, so the Navigation overlay and Play use it;
 * - its `navData` is set to the asset's GUID through [setNavData], an undoable field edit.
 *
 * A bake is cancelled when Play starts or another scene opens.
 */
class NavBakes(
    private val queries: () -> ScenePhysicsQueries?,
    private val paths: () -> AssetPaths?,
    private val setNavData: (NavigationComponent, String) -> Unit,
    private val report: (String, Throwable?) -> Unit = { _, _ -> },
    private val launch: (Runnable) -> Unit = NavBakeJob.THREAD,
) {
    /** How a component's last bake ended. */
    sealed class Outcome {
        data class Saved(val path: String, val millis: Float) : Outcome()
        data class Failed(val reason: String) : Outcome()
        data object Cancelled : Outcome()
    }

    private val jobs = IdentityHashMap<NavigationComponent, NavBakeJob>()
    private val outcomes = IdentityHashMap<NavigationComponent, Outcome>()

    fun job(navigation: NavigationComponent): NavBakeJob? = jobs[navigation]

    fun outcome(navigation: NavigationComponent): Outcome? = outcomes[navigation]

    val running: Boolean get() = jobs.isNotEmpty()

    /** Starts baking [owner]'s Navigation of [scene] (main thread); false while it bakes, in Play or without physics. */
    fun start(scene: Scene, owner: GameObject): Boolean {
        val navigation = owner.getComponent<NavigationComponent>() ?: return false
        if (scene.isRunning || jobs.containsKey(navigation)) return false
        val q = queries() ?: return false
        val job = NavBakeJob.start(scene, owner, q, launch) ?: return false
        jobs[navigation] = job
        outcomes.remove(navigation)
        return true
    }

    fun cancel(navigation: NavigationComponent) {
        jobs[navigation]?.cancel()
    }

    /** Serves the running bakes for at most [budgetNanos] in all, and finishes those that are done (main thread). */
    fun update(current: Scene?, budgetNanos: Long = FRAME_BUDGET_NANOS) {
        if (jobs.isEmpty()) return
        jobs.values.forEach { job -> if (job.scene !== current || job.scene.isRunning) job.cancel() }
        val live = jobs.values.filter { !it.finished && !it.cancelled }
        if (live.isNotEmpty()) {
            val share = budgetNanos / live.size
            live.forEach { it.serve(share) }
        }
        // One read of each worker's flag: a bake ending between two reads must not be dropped unfinished.
        val done = jobs.values.filter { it.finished }
        done.forEach { job ->
            finish(job)
            jobs.remove(job.navigation)
        }
    }

    private fun finish(job: NavBakeJob) {
        val navigation = job.navigation
        val grid = job.grid
        outcomes[navigation] = when {
            job.failure != null -> {
                report("Navigation bake of '${job.owner.name}' failed", job.failure)
                Outcome.Failed(job.failure?.message ?: job.failure!!.javaClass.simpleName)
            }
            grid == null || job.cancelled -> Outcome.Cancelled
            else -> save(job, grid)
        }
    }

    private fun save(job: NavBakeJob, grid: NavGrid): Outcome {
        val navigation = job.navigation
        navigation.grid = grid
        navigation.bakedCells = grid.walkableCount
        navigation.bakeMillis = job.millis
        val p = paths()
        val root = p?.projectRoot ?: return Outcome.Failed("no project")
        return try {
            val taken = otherNavData(job.scene, navigation)
            val existing = navigation.navData.takeIf { it.isNotBlank() }?.let { ReferenceResolver(p).resolve(it) }?.let { File(root, it) }
            val file = target(root, job.scene.name, job.owner.name, existing, taken)
            NavFormat.write(file, grid)
            val guid = AssetRegistry(root).register(file).value
            NavAssets.invalidate(guid)
            if (navigation.navData != guid) setNavData(navigation, guid)
            Outcome.Saved(file.relativeTo(root).invariantSeparatorsPath, job.millis)
        } catch (e: Exception) {
            report("Navigation of '${job.owner.name}' could not be saved", e)
            Outcome.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    /** The `navData` GUIDs of the scene's other Navigation components. */
    private fun otherNavData(scene: Scene, navigation: NavigationComponent): Set<String> {
        val found = HashSet<String>()
        fun walk(go: GameObject) {
            go.getComponent<NavigationComponent>()?.takeIf { it !== navigation && it.navData.isNotBlank() }?.let { found += it.navData }
            go.children.forEach(::walk)
        }
        walk(scene)
        return found
    }

    companion object {
        /** The editor's bakes, set when the editor starts; the Navigation inspector's Bake uses them. */
        var shared: NavBakes? = null

        /** The component field a bake sets to the saved `.nav`'s GUID. */
        val NAV_DATA: Field = NavigationComponent::class.java.getDeclaredField("navData")

        /** Main-thread time given to the bakes' queries per frame (ns). */
        const val FRAME_BUDGET_NANOS = 6_000_000L

        /**
         * Where a bake is saved: [existing] (the `.nav` the component names) when it is a project `.nav`; else
         * `Scenes/<scene>.nav`, unless another Navigation of the scene ([taken] GUIDs) uses that file, then
         * `Scenes/<scene>_<object>.nav` (numbered when needed).
         */
        fun target(root: File, sceneName: String, ownerName: String, existing: File?, taken: Set<String>): File {
            if (existing != null && existing.extension == NavFormat.EXTENSION && existing.absoluteFile.startsWith(root.absoluteFile)) return existing
            val dir = ProjectLayout.scenesDir(root)
            val scene = safe(sceneName)
            fun free(file: File) = !file.exists() || AssetMeta.read(file)?.guid?.value !in taken
            File(dir, "$scene.${NavFormat.EXTENSION}").takeIf(::free)?.let { return it }
            val base = "${scene}_${safe(ownerName)}"
            File(dir, "$base.${NavFormat.EXTENSION}").takeIf(::free)?.let { return it }
            var n = 2
            while (true) File(dir, "$base $n.${NavFormat.EXTENSION}").takeIf(::free)?.let { return it } ?: n++
        }

        private fun safe(name: String): String = name.trim().replace(UNSAFE, "_").ifBlank { "Navigation" }

        private val UNSAFE = Regex("[^A-Za-z0-9 _.-]")
    }
}
