package com.pafoid.skate.engine.assets.loading

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.core.JobSystem
import java.io.FileNotFoundException
import java.util.Collections
import java.util.concurrent.ConcurrentLinkedQueue

/** One call of [AssetPreloader.preload]. Main thread. */
class Preload internal constructor(val references: List<String>, internal val owner: Any?) {
    private val actions = ArrayList<() -> Unit>()
    private val failed = ArrayList<String>()
    internal var items: List<PreloadItem>? = null
    internal var prefabs: Set<String> = emptySet()

    /** 0 to 1; never falls. */
    val progress: Float
        get() = items.let { all ->
            when {
                isReady -> 1f
                all.isNullOrEmpty() -> 0f
                else -> all.sumOf { it.state.ordinal } / (all.size * PreloadItem.State.DONE.ordinal.toFloat())
            }
        }

    /** Everything is loaded, except [failures]. */
    var isReady = false
        private set

    /** The scene that asked ended first: it never gets ready. */
    var isCancelled = false
        internal set

    /** What could not be loaded: its path and why. Spawning still works, with the engine's stand-ins. */
    val failures: List<String> get() = failed

    /** Calls [action] on the main thread once everything is loaded; at once when it is already. */
    fun onReady(action: () -> Unit) {
        if (isReady) action() else actions += action
    }

    internal fun fail(what: String) {
        failed += what
    }

    internal fun finish(onError: (String) -> Unit) {
        isReady = true
        actions.forEach { action ->
            runCatching(action).onFailure { onError("A preload's ready action failed: ${it.message}") }
        }
        actions.clear()
    }
}

internal class PreloadItem(val item: AheadItem) {
    enum class State { WAITING, DECODED, DONE }

    var state = State.WAITING
    var failure: String? = null
}

/**
 * Loads prefabs, and anything they use, while the game runs, so that spawning them later reads and uploads nothing.
 * Files are read and decoded on a few workers, and [update] uploads them within a time budget. What is uploaded stays
 * loaded as every other asset does; a [Preload] still loading when the scene that asked ends is cancelled. Spawning a
 * prefab that is still loading waits for what it needs. Every call is made on the main thread.
 */
class AssetPreloader internal constructor(
    private val assets: AssetsManager,
    private val jobs: JobSystem,
    private val planner: PreloadPlanner,
    private val owner: () -> Any?,
    private val onError: (String) -> Unit,
) {
    private val running = ArrayList<Preload>()
    private val items = LinkedHashMap<AheadItem, PreloadItem>()
    private val results = ConcurrentLinkedQueue<() -> Unit>()
    private val decoding = ArrayDeque<PreloadItem>()
    private val uploading = ArrayDeque<PreloadItem>()
    private var ahead = 0

    /**
     * Starts loading [references]: project prefabs by asset path or GUID, engine prefabs by id (`crate`), and models,
     * textures, materials and clips by path, GUID or `engine:` reference. One that cannot be loaded is reported and
     * listed in [Preload.failures]; the others load.
     */
    fun preload(references: Collection<String>): Preload {
        val preload = Preload(references.distinct(), owner())
        running += preload
        jobs.runAsync {
            val refs = Collections.synchronizedList(ArrayList<PreloadPlanner.Plan>())
            val failures = Collections.synchronizedList(ArrayList<String>())
            jobs.forEachParallel(preload.references, WORKERS - 1) { reference ->
                runCatching { planner.plan(reference) }.onSuccess(refs::add)
                    .onFailure { failures += "$reference: ${reason(it)}" }
            }
            val wanted = refs.fold(SceneAssetRefs()) { all, plan -> all + plan.refs }
            val found = runCatching { assets.aheadItems(wanted, helpers = WORKERS - 1) }
                .onFailure { failures += reason(it) }.getOrDefault(emptyList())
            results += { begin(preload, found, refs.flatMapTo(HashSet()) { it.prefabs }, failures) }
        }
        return preload
    }

    private fun begin(preload: Preload, found: List<AheadItem>, prefabs: Set<String>, failures: List<String>) {
        if (preload.isCancelled) return
        failures.forEach { report(preload, it) }
        preload.prefabs = prefabs
        preload.items = found.map { item -> items.getOrPut(item) { PreloadItem(item).also(decoding::add) } }
    }

    private fun report(preload: Preload, failure: String) {
        preload.fail(failure)
        onError("Could not load ahead $failure")
    }

    /** Once a frame: uploads what the workers have read, a step at a time until [budgetNanos] have passed. */
    fun update(budgetNanos: Long = FRAME_BUDGET_NANOS) {
        if (running.isEmpty() && items.isEmpty() && results.isEmpty()) return
        val start = System.nanoTime()
        cancelEnded()
        while (true) (results.poll() ?: break)()
        startDecoding()
        var steps = 0
        do {
            val item = uploading.firstOrNull() ?: break
            uploadStep(item)
        } while (++steps < FRAME_STEPS && System.nanoTime() - start < budgetNanos)
        finishReady()
    }

    private fun cancelEnded() {
        val current = owner()
        val ended = running.filter { it.owner !== current }
        if (ended.isEmpty()) return
        ended.forEach { it.isCancelled = true }
        running -= ended.toSet()
        if (running.isEmpty()) assets.heldTexts.clear()
        val kept = running.flatMapTo(HashSet()) { it.items.orEmpty() }
        decoding.filter { it !in kept }.forEach { items.remove(it.item) }
        decoding.retainAll(kept)
    }

    /** Few at a time: each decoded image waits in memory for its upload. */
    private fun startDecoding() {
        while (ahead < WORKERS) {
            val next = decoding.removeFirstOrNull() ?: return
            ahead++
            jobs.runAsync {
                val failure = assets.ahead.decode(next.item)
                results += {
                    next.state = PreloadItem.State.DECODED
                    next.failure = failure?.let(::reason)
                    uploading += next
                }
            }
        }
    }

    private fun uploadStep(item: PreloadItem) {
        val done = runCatching { assets.ahead.step(item.item) }
            .onFailure { item.failure = reason(it) }.getOrDefault(true)
        if (!done) return
        uploading.removeFirst()
        ahead--
        item.state = PreloadItem.State.DONE
        items.remove(item.item)
    }

    private fun finishReady() {
        val loading = running.filterNot { it.isReady }
        for (preload in loading.filter { p -> p.items?.all { it.state == PreloadItem.State.DONE } == true }) {
            preload.items.orEmpty().forEach { item -> item.failure?.let { report(preload, "${item.item.path}: $it") } }
            preload.prefabs.forEach(planner::loaded)
            preload.finish(onError)
        }
    }

    private fun reason(error: Throwable): String =
        if (error is FileNotFoundException) "there is no such file" else error.message ?: error.toString()

    private companion object {
        const val FRAME_BUDGET_NANOS = 2_000_000L

        /** The driver copies after the call returns, so the time budget alone would let a frame send too much. */
        const val FRAME_STEPS = 4

        /** Half the cores, as the game needs the others. */
        val WORKERS = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 8)
    }
}
