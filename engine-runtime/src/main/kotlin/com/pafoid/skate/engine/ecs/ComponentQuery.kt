package com.pafoid.skate.engine.ecs

import java.util.concurrent.atomic.AtomicLong
import kotlin.reflect.KClass

/**
 * Global structure version. Bumped whenever a component or child is added/removed anywhere in the ECS.
 * Queries compare against it, so no system needs its own dirty flag.
 */
object EcsChanges {
    /** Atomic: a scene prepared on a loader thread bumps it too; a lost bump could leave a query stale. */
    private val counter = AtomicLong(0L)

    val version: Long get() = counter.get()

    fun touch() {
        counter.incrementAndGet()
    }
}

/** Which depths of the hierarchy a [ComponentQuery] visits. */
enum class Nesting {
    /** Every descendant (pre-order). */
    ALL,

    /** Only the root's direct children. */
    TOP_LEVEL,

    /** A match hides the matches under it: the nearest owner wins. */
    OUTERMOST,
}

/**
 * Cached query over the descendants of [root] (pre-order, parents before children, as [nesting] selects) that have all
 * [required] component types (subtypes/interfaces match). [topLevelOnly] = true is the older spelling of
 * [Nesting.TOP_LEVEL] and wins over [nesting]. The result is rebuilt lazily when the
 * root or the ECS structure version changed; dead objects (and disabled ones, unless
 * [includeDisabled]) and objects outside [layerMask] are filtered when reading.
 */
class ComponentQuery(
    private val root: () -> GameObject,
    private val required: List<KClass<*>>,
    private val topLevelOnly: Boolean = false,
    private val includeDisabled: Boolean = false,
    private val layerMask: Int = ALL_LAYERS_MASK,
    nesting: Nesting = Nesting.ALL,
) {
    private val nesting = if (topLevelOnly) Nesting.TOP_LEVEL else nesting

    private var snapshot: List<GameObject> = emptyList()
    private var builtVersion = -1L
    private var builtRoot: GameObject? = null
    private var forced = true

    var rebuildCount = 0
        private set

    fun invalidate() {
        forced = true
    }

    @PublishedApi internal fun refresh(): List<GameObject> {
        val currentRoot = root()
        if (forced || builtVersion != EcsChanges.version || builtRoot !== currentRoot) {
            val result = ArrayList<GameObject>()
            collect(currentRoot, result)
            snapshot = result
            builtVersion = EcsChanges.version
            builtRoot = currentRoot
            forced = false
            rebuildCount++
        }
        return snapshot
    }

    private fun collect(parent: GameObject, out: MutableList<GameObject>) {
        for (child in parent.children) {
            val matches = required.all { type -> child.components.any { type.java.isInstance(it) } }
            if (matches) out.add(child)
            when (nesting) {
                Nesting.ALL -> collect(child, out)
                Nesting.TOP_LEVEL -> Unit
                Nesting.OUTERMOST -> if (!matches) collect(child, out)
            }
        }
    }

    @PublishedApi internal fun isLive(go: GameObject) = !go.isDead && (includeDisabled || go.isEnabled) &&
        (layerMask and layerBit(go.layer)) != 0

    /** Live matching entities. Iterates a stable snapshot: structural changes show up on the next access. */
    val entities: List<GameObject> get() = refresh().filter { isLive(it) }

    inline fun forEach(action: (GameObject) -> Unit) {
        for (go in refresh()) if (isLive(go)) action(go)
    }
}
