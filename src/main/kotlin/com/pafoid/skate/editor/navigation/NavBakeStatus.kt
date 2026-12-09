package com.pafoid.skate.editor.navigation

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.NavigationComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.navigation.NavGrid
import com.pafoid.skate.engine.gameplay.navigation.NavSources
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f
import java.util.WeakHashMap

/** Whether a Navigation's grid matches the level (EDT-167). */
enum class NavBakeState {
    /** No grid and no saved `.nav`: Play bakes one when it starts. */
    NOT_BAKED,

    /** The grid was baked from the level as it is now. */
    BAKED,

    /** Static colliders or the bake settings changed since: Play bakes again unless you do. */
    STALE,
}

object NavBakeStatus {
    /** The state of [grid] for a level whose hash is [currentHash] (null: not known yet, taken as matching). */
    fun of(grid: NavGrid?, currentHash: Long?): NavBakeState = when {
        grid == null -> NavBakeState.NOT_BAKED
        currentHash != null && grid.sourceHash != currentHash -> NavBakeState.STALE
        else -> NavBakeState.BAKED
    }
}

/**
 * The level hash each Navigation's grid is compared with ([NavSources.hash]: every static collider and the bake
 * settings), computed at most every [intervalMs] per component, since it walks the whole scene.
 */
class LevelHashes(private val intervalMs: Long = 500L, private val clock: () -> Long = System::currentTimeMillis) {
    private class Entry(val at: Long, val hash: Long)

    private val entries = WeakHashMap<NavigationComponent, Entry>()

    fun of(scene: Scene, owner: GameObject, nav: NavigationComponent): Long {
        val now = clock()
        entries[nav]?.takeIf { now - it.at < intervalMs }?.let { return it.hash }
        val center = owner.getComponent<Transform>()?.worldMatrix?.getTranslation(Vector3f()) ?: Vector3f()
        val hash = NavSources.hash(scene, nav.bakeSettings(center))
        entries[nav] = Entry(now, hash)
        return hash
    }

    /** Forgets [nav]'s hash, so the next [of] computes it again (after a bake). */
    fun invalidate(nav: NavigationComponent) {
        entries.remove(nav)
    }

    companion object {
        val shared = LevelHashes()
    }
}
