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

enum class NavBakeState {
    NOT_BAKED,

    BAKED,

    STALE,
}

object NavBakeStatus {
    fun of(grid: NavGrid?, currentHash: Long?): NavBakeState = when {
        grid == null -> NavBakeState.NOT_BAKED
        currentHash != null && grid.sourceHash != currentHash -> NavBakeState.STALE
        else -> NavBakeState.BAKED
    }
}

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

    fun invalidate(nav: NavigationComponent) {
        entries.remove(nav)
    }

    companion object {
        val shared = LevelHashes()
    }
}
