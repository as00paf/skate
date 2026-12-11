package com.pafoid.skate.editor.navigation

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.NavigationComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.navigation.NavBakeSettings
import com.pafoid.skate.engine.gameplay.navigation.NavBaker
import com.pafoid.skate.engine.gameplay.navigation.NavGrid
import com.pafoid.skate.engine.gameplay.navigation.NavSources
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import org.joml.Vector3f
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.CancellationException
import kotlin.math.ceil
import kotlin.math.max

class NavBakeJob internal constructor(
    val scene: Scene,
    val owner: GameObject,
    val navigation: NavigationComponent,
    val settings: NavBakeSettings,
    val sourceHash: Long,
    private val statics: Set<GameObject>,
    queries: ScenePhysicsQueries,
    launch: (Runnable) -> Unit,
) {
    private val bridge = MainThreadQueries(queries)

    val columns: Int = max(1, ceil((settings.max.x - settings.min.x) / settings.cellSize).toInt()) *
        max(1, ceil((settings.max.z - settings.min.z) / settings.cellSize).toInt())

    @Volatile
    var grid: NavGrid? = null
        private set

    @Volatile
    var failure: Throwable? = null
        private set

    /** Duration of the worker's bake (ms). */
    @Volatile
    var millis: Float = 0f
        private set

    @Volatile
    var finished: Boolean = false
        private set

    val cancelled: Boolean get() = bridge.cancelled

    val progress: Float get() = if (finished) 1f else (bridge.raycastAllCount.toFloat() / columns).coerceIn(0f, MAX_RUNNING_PROGRESS)

    init {
        launch(Runnable {
            val start = System.nanoTime()
            try {
                grid = NavBaker.bake(settings, bridge, { it != null && it in statics }, sourceHash)
            } catch (_: CancellationException) {
                // cancelled: no grid
            } catch (e: Throwable) {
                failure = e
            } finally {
                millis = (System.nanoTime() - start) / 1e6f
                finished = true
            }
        })
    }

    fun serve(budgetNanos: Long): Int = bridge.serve(budgetNanos)

    fun cancel() = bridge.cancel()

    companion object {
        /** Progress shown while the worker still runs (the erosion pass comes after the last column). */
        private const val MAX_RUNNING_PROGRESS = 0.99f

        /** A worker thread per bake (daemon: it never keeps the editor open). */
        val THREAD: (Runnable) -> Unit = { Thread(it, "nav-bake").apply { isDaemon = true }.start() }

        /**
         * Starts baking [owner]'s navigation in [scene] through [queries]; reads the scene now, on the calling (main)
         * thread.
         */
        fun start(scene: Scene, owner: GameObject, queries: ScenePhysicsQueries, launch: (Runnable) -> Unit = THREAD): NavBakeJob? {
            val navigation = owner.getComponent<NavigationComponent>() ?: return null
            val center = owner.getComponent<Transform>()?.worldMatrix?.getTranslation(Vector3f()) ?: Vector3f()
            val settings = navigation.bakeSettings(center)
            val hash = NavSources.hash(scene, settings)
            return NavBakeJob(scene, owner, navigation, settings, hash, staticObjects(scene), queries, launch)
        }

        /** Every object of [root] that is part of the static level, by identity (read on the main thread). */
        internal fun staticObjects(root: GameObject): Set<GameObject> {
            val found = Collections.newSetFromMap(IdentityHashMap<GameObject, Boolean>())
            fun walk(go: GameObject) {
                if (NavSources.isStatic(go)) found += go
                go.children.forEach(::walk)
            }
            walk(root)
            return found
        }
    }
}
