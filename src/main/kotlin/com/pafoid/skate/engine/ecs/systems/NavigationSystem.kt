package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.assets.navigation.NavAssets
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.NavigationComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.navigation.NavBaker
import com.pafoid.skate.engine.gameplay.navigation.NavGrid
import com.pafoid.skate.engine.gameplay.navigation.NavPathQuery
import com.pafoid.skate.engine.gameplay.navigation.NavPathRequest
import com.pafoid.skate.engine.gameplay.navigation.NavSources
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import org.joml.Vector3f
import kotlin.reflect.KClass
import kotlin.system.measureNanoTime

/**
 * Navigation at runtime: when Play starts, gives every [NavigationComponent] a grid of the current level: its saved
 * `.nav` asset (found through [assetPaths]) when that was baked from the same level, else a bake through the physics
 * scene [queries] (no grid, or the level changed since: static colliders added, moved or edited; its settings edited);
 * then answers path requests, spending at most the component's `maxExpansionsPerFrame` search steps per
 * frame across all of them, oldest first, so a burst of requests spreads over frames.
 */
class NavigationSystem(
    private val assetPaths: () -> AssetPaths? = { null },
    private val queries: () -> ScenePhysicsQueries?,
) : System() {

    override val runsAfter: List<KClass<out System>> = listOf(PhysicsSystem::class)

    private val navigations = query(NavigationComponent::class, Transform::class)
    private val pending = ArrayDeque<NavPathRequest>()
    private var checked = false

    override fun update(dt: Float) {
        if (!scene.isRunning) {
            checked = false
            pending.clear()
            return
        }
        if (!checked) {
            checked = true
            navigations.forEach { bakeIfStale(it) }
        }
        serve()
    }

    /**
     * Bakes [go]'s navigation unless its grid, or else its saved `.nav` asset, is already baked from the current level;
     * true when it baked.
     */
    fun bakeIfStale(go: GameObject): Boolean {
        val nav = go.getComponent<NavigationComponent>()?.takeIf { it.enabled } ?: return false
        val hash = NavSources.hash(scene, nav.bakeSettings(center(go)))
        if (nav.grid?.sourceHash == hash) return false
        if (nav.grid == null) {
            val saved = savedGrid(nav)
            if (saved?.sourceHash == hash) {
                nav.grid = saved
                nav.bakedCells = saved.walkableCount
                nav.bakeMillis = 0f
                return false
            }
        }
        return bake(go) != null
    }

    private fun savedGrid(nav: NavigationComponent): NavGrid? {
        if (nav.navData.isBlank()) return null
        val paths = assetPaths() ?: return null
        return NavAssets.get(nav.navData, paths)
    }

    /** Bakes [go]'s navigation now (the editor's Bake button, a level change); null without a navigation or physics. */
    fun bake(go: GameObject): NavGrid? {
        val nav = go.getComponent<NavigationComponent>() ?: return null
        val q = queries() ?: return null
        val settings = nav.bakeSettings(center(go))
        val grid: NavGrid
        val nanos = measureNanoTime { grid = NavBaker.bake(settings, q, NavSources::isStatic, NavSources.hash(scene, settings)) }
        nav.grid = grid
        nav.bakedCells = grid.walkableCount
        nav.bakeMillis = nanos / 1e6f
        return grid
    }

    /** The baked grid covering [position] (its column inside the grid), else the first baked one; null when none. */
    fun navigationAt(position: Vector3f): NavGrid? {
        var first: NavGrid? = null
        navigations.forEach { go ->
            val grid = go.getComponent<NavigationComponent>()?.takeIf { it.enabled }?.grid ?: return@forEach
            if (grid.inside(grid.cellX(position.x), grid.cellZ(position.z))) return grid
            if (first == null) first = grid
        }
        return first
    }

    /** Queues a path search from [from] to [to]; the request is done within a few frames (at once without a grid). */
    fun requestPath(from: Vector3f, to: Vector3f): NavPathRequest {
        val grid = navigationAt(from) ?: return NavPathRequest(null)
        return NavPathRequest(NavPathQuery(grid, from, to)).also { pending += it }
    }

    private fun serve() {
        var budget = budget()
        while (budget > 0 && pending.isNotEmpty()) {
            val request = pending.first()
            val query = request.query
            if (query == null || query.done) {
                pending.removeFirst()
                continue
            }
            budget -= query.step(budget)
            if (query.done) pending.removeFirst()
        }
    }

    private fun budget(): Int {
        var budget = 0
        navigations.forEach { go -> go.getComponent<NavigationComponent>()?.takeIf { it.enabled }?.let { budget = maxOf(budget, it.maxExpansionsPerFrame) } }
        return budget
    }

    private fun center(go: GameObject): Vector3f = go.getComponent<Transform>()!!.worldMatrix.getTranslation(Vector3f())
}
