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

class NavBakes(
    private val queries: () -> ScenePhysicsQueries?,
    private val paths: () -> AssetPaths?,
    private val setNavData: (NavigationComponent, String) -> Unit,
    private val report: (String, Throwable?) -> Unit = { _, _ -> },
    private val launch: (Runnable) -> Unit = NavBakeJob.THREAD,
) {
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

    fun update(current: Scene?, budgetNanos: Long = FRAME_BUDGET_NANOS) {
        if (jobs.isEmpty()) return
        jobs.values.forEach { job -> if (job.scene !== current || job.scene.isRunning) job.cancel() }
        val live = jobs.values.filter { !it.finished && !it.cancelled }
        if (live.isNotEmpty()) {
            val share = budgetNanos / live.size
            live.forEach { it.serve(share) }
        }
        // Read once: a bake ending between two reads would be dropped unfinished
        val done = jobs.values.filter { it.finished }
        done.forEach { job ->
            finish(job)
            jobs.remove(job.navigation)
        }
    }

    private fun finish(job: NavBakeJob) {
        val navigation = job.navigation
        val grid = job.grid
        val failure = job.failure
        outcomes[navigation] = when {
            failure != null -> {
                report("Navigation bake of '${job.owner.name}' failed", failure)
                Outcome.Failed(failure.message ?: failure.javaClass.simpleName)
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
            val own = otherNavData(job.scene, navigation)
            val elsewhere = lazy { otherSceneTexts(root, job.scene) }
            val taken = { guid: String -> guid in own || elsewhere.value.any { guid in it } }
            val existing = navigation.navData.takeIf { it.isNotBlank() }
                ?.let { ReferenceResolver(p).resolve(it) }?.let { File(root, it) }
            val projectDir = root.absoluteFile.normalize()
            val sceneFile = job.scene.sourceFile?.takeIf { it.startsWith(projectDir) }
            val sceneName = sceneFile?.nameWithoutExtension ?: job.scene.name
            val dir = sceneFile?.let { File(root, it.parentFile.relativeTo(projectDir).path) }
                ?: ProjectLayout.scenesDir(root)
            val inProject = existing?.takeIf { it.absoluteFile.normalize().startsWith(projectDir) }
            val file = target(dir, sceneName, job.owner.name, inProject, taken)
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

    private fun otherSceneTexts(root: File, scene: Scene): List<String> = root.walkTopDown()
        .onEnter { dir ->
            val skipped = dir.name.startsWith(".") || dir.name.equals(ProjectLayout.BUILDS_DIR, ignoreCase = true)
            dir == root || !skipped
        }
        .filter { it.extension == "scene" && it.absoluteFile.normalize() != scene.sourceFile }
        .map { it.readText() }
        .toList()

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
        var shared: NavBakes? = null

        val NAV_DATA: Field = NavigationComponent::class.java.getDeclaredField("navData")

        const val FRAME_BUDGET_NANOS = 6_000_000L

        fun target(
            dir: File,
            sceneName: String,
            ownerName: String,
            existing: File?,
            taken: (String) -> Boolean,
        ): File {
            val scene = safe(sceneName)
            val standard = File(dir, "$scene.${NavFormat.EXTENSION}")
            val base = "${scene}_${safe(ownerName)}"
            val numbered = generateSequence(2) { it + 1 }.map { File(dir, "$base $it.${NavFormat.EXTENSION}") }
            fun free(file: File) = !file.exists() || AssetMeta.read(file)?.guid?.value?.let(taken) != true
            val own = existing?.takeIf { it.extension == NavFormat.EXTENSION }
                ?.takeIf { it.absoluteFile.normalize() == standard.absoluteFile.normalize() || free(it) }
            return own ?: (sequenceOf(standard, File(dir, "$base.${NavFormat.EXTENSION}")) + numbered).first(::free)
        }

        private fun safe(name: String): String = name.trim().replace(UNSAFE, "_").ifBlank { "Navigation" }

        private val UNSAFE = Regex("[^A-Za-z0-9 _.-]")
    }
}
