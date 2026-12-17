package com.pafoid.skate.android

import android.util.Log
import com.pafoid.skate.android.game.EngineGame
import java.lang.ref.WeakReference

/**
 * Holds one game's engine parts weakly (the watch must not be what keeps them) and checks, once the player has closed,
 * that a collection frees them. The showcase holds about 400 MB of the emulator's 576 MB heap: a game left reachable
 * makes the next test's load run out of memory.
 */
class HeapWatch(private val label: String) {
    @Volatile private var refs: Map<String, WeakReference<out Any?>> = emptyMap()

    /** Call from the frame callback: takes the references on the first frame only. */
    fun frame(frame: EngineGame.Frame) {
        if (refs.isNotEmpty()) return
        val engine = frame.engine
        refs = linkedMapOf(
            "engine" to WeakReference(engine),
            "scene" to WeakReference(engine.sceneManager.currentScene),
            "assets" to WeakReference(engine.assetsManager),
            "renderer" to WeakReference(engine.renderer),
            "systems" to WeakReference(engine.systemManager),
            "audio" to WeakReference(engine.audioEngine),
            "device" to WeakReference(frame.device),
        )
    }

    /** Collects until every watched part is gone or [timeoutSeconds] pass; returns those still reachable. */
    @Suppress("ExplicitGarbageCollectionCall") // collecting is what this checks
    fun awaitCollected(timeoutSeconds: Long = COLLECT_TIMEOUT_SECONDS): Set<String> {
        val end = System.nanoTime() + timeoutSeconds * 1_000_000_000L
        while (true) {
            Runtime.getRuntime().gc()
            System.runFinalization()
            val alive = refs.filterValues { it.get() != null }.keys
            if (alive.isEmpty() || System.nanoTime() >= end) {
                val used = Runtime.getRuntime().let { (it.totalMemory() - it.freeMemory()) shr 20 }
                Log.i(PlayerActivity.TAG, "$label after close: $used MB of heap in use, still reachable: $alive")
                return alive
            }
            Thread.sleep(POLL_MS)
        }
    }

    private companion object {
        const val COLLECT_TIMEOUT_SECONDS = 30L
        const val POLL_MS = 200L
    }
}
