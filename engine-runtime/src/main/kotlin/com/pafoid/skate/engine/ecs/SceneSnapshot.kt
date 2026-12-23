package com.pafoid.skate.engine.ecs

import kotlinx.serialization.json.JsonObject
import java.util.concurrent.TimeUnit

/**
 * What [SceneManager.saveScene] writes, read from the scene in small steps so no frame waits for a large scene
 * ([SceneManager.snapshotForSave]). It mixes old and new state when the scene changes before [isComplete]: drop it
 * then.
 */
class SceneSnapshot internal constructor(steps: Sequence<JsonObject?>) {
    private val steps = steps.iterator()

    internal var root: JsonObject? = null
        private set

    val isComplete: Boolean get() = root != null

    /** Runs steps on the calling (main) thread for about [budgetMs], at least one. True once complete. */
    fun advance(budgetMs: Long): Boolean {
        val end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(budgetMs)
        while (root == null && steps.hasNext()) {
            root = steps.next()
            if (System.nanoTime() >= end) break
        }
        return isComplete
    }
}

internal object WithoutChildren {
    private val current = ThreadLocal<Boolean>()

    val active: Boolean get() = current.get() == true

    fun <T> use(block: () -> T): T {
        current.set(true)
        try {
            return block()
        } finally {
            current.remove()
        }
    }
}
