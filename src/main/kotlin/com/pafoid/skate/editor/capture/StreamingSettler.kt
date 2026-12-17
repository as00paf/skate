package com.pafoid.skate.editor.capture

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.systems.TerrainStreamingSystem
import com.pafoid.skate.engine.getComponent

/**
 * Waits until terrain streaming has nothing left to do, so a capture's shots never depend on how fast the background
 * chunk loads ran (CLI-21). The render host runs it after every simulated frame: it runs the streaming update alone
 * (no simulation) until every streamed terrain has no load in flight or queued, its chunk set stopped changing (also
 * capped evictions) and its overview is built. Then, when a far-field macro is still missing, it renders once to
 * start the bake and waits for it.
 *
 * Settling every frame, not only before shots, keeps each frame's streaming state the same from run to run: a frame
 * starts with nothing in flight, so the loads it starts, and what they leave resident, do not depend on timing.
 */
class StreamingSettler(
    private val terrains: () -> List<Terrain>,
    private val update: () -> Unit,
    private val render: () -> Unit,
    val timeoutNanos: Long = DEFAULT_TIMEOUT_NANOS,
    private val clock: () -> Long = System::nanoTime,
    private val sleep: (Long) -> Unit = Thread::sleep,
) {
    /** One streamed terrain as the settler sees it. */
    interface Terrain {
        val name: String

        /** Chunk loads running on workers. */
        val loading: Int

        /** Chunks the last streaming update still wanted loaded. */
        val queued: Int

        /** Changes whenever a chunk is put or removed. */
        val version: Long
        val overviewReady: Boolean
        val macroReady: Boolean
    }

    sealed interface Outcome {
        /** [changed]: the terrain changed since the frame rendered, so a shot of it must render again. */
        data class Settled(val changed: Boolean) : Outcome

        /** [detail] names what was still pending. */
        data class TimedOut(val detail: String) : Outcome
    }

    fun settle(): Outcome {
        val list = terrains()
        if (list.isEmpty()) return Outcome.Settled(changed = false)
        val deadline = clock() + timeoutNanos
        val changed = awaitChunks(list, deadline)
        val baking = changed != null && !list.all { it.macroReady }
        val settled = changed != null && (!baking || awaitMacros(list, deadline))
        return if (settled) Outcome.Settled(changed == true || baking) else Outcome.TimedOut(pending(list))
    }

    /** Streaming updates until nothing loads and nothing moves: whether the chunks changed, null past [deadline]. */
    private fun awaitChunks(list: List<Terrain>, deadline: Long): Boolean? {
        var changed = false
        var settled = false
        while (!settled && clock() < deadline) {
            val before = list.map { it.version }
            update()
            val same = list.map { it.version } == before
            changed = changed || !same
            settled = same && list.all(::idle)
            // Something moved: look again at once; else give the workers time
            if (!settled && same) sleep(POLL_MILLIS)
        }
        return if (settled) changed else null
    }

    private fun idle(t: Terrain): Boolean = t.loading == 0 && t.queued == 0 && t.overviewReady

    /**
     * The far-field macro bakes on a worker once a frame has drawn the terrain with its overview: one render starts
     * the missing bakes, then it waits for them. False when they did not land before [deadline].
     */
    private fun awaitMacros(list: List<Terrain>, deadline: Long): Boolean {
        render()
        while (!list.all { it.macroReady } && clock() < deadline) sleep(POLL_MILLIS)
        return list.all { it.macroReady }
    }

    /** The terrains with something pending; all of them when only their chunk sets kept changing. */
    private fun pending(list: List<Terrain>): String {
        val reasons = list.map { t ->
            t to buildList {
                if (t.loading > 0) add("${t.loading} loading")
                if (t.queued > 0) add("${t.queued} queued")
                if (!t.overviewReady) add("overview not built")
                if (t.overviewReady && !t.macroReady) add("far-field colours not baked")
            }
        }
        val pending = reasons.filter { it.second.isNotEmpty() }
        if (pending.isEmpty()) return list.joinToString("; ") { "${it.name}: chunks still changing" }
        return pending.joinToString("; ") { (t, why) -> why.joinToString(", ", prefix = "${t.name}: ") }
    }

    companion object {
        const val DEFAULT_TIMEOUT_NANOS = 30_000_000_000L
        const val POLL_MILLIS = 5L

        /** Streamed terrains of [scene] seen through [streaming]; [render] draws one frame. */
        fun forScene(scene: Scene, streaming: TerrainStreamingSystem, render: () -> Unit): StreamingSettler =
            StreamingSettler(
                terrains = { streamedTerrains(scene).map { EngineTerrain(it, streaming) } },
                update = { streaming.update(0f) },
                render = render,
            )

        fun streamedTerrains(root: GameObject): List<TerrainComponent> {
            val out = ArrayList<TerrainComponent>()
            fun visit(go: GameObject) {
                go.getComponent<TerrainComponent>()?.takeIf(::isStreamed)?.let(out::add)
                go.children.forEach(::visit)
            }
            visit(root)
            return out
        }

        private fun isStreamed(t: TerrainComponent): Boolean =
            t.enabled && t.runtime.streamed && t.runtime.layout != null
    }

    private class EngineTerrain(
        private val terrain: TerrainComponent,
        private val streaming: TerrainStreamingSystem,
    ) : Terrain {
        override val name: String get() = terrain.gameObject?.name ?: "Terrain"
        override val loading: Int get() = streaming.streamer(terrain)?.loading ?: 0
        override val queued: Int get() = streaming.streamer(terrain)?.queued ?: 0
        override val version: Long get() = terrain.runtime.version
        override val overviewReady: Boolean get() = terrain.runtime.overview != null
        override val macroReady: Boolean get() = terrain.runtime.macro != null
    }
}
