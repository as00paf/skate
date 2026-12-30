package com.pafoid.skate.engine.terrain.surface

import com.pafoid.skate.engine.assets.data.models.AlphaMode
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Collider3D
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.trails.TrailStampSink
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.marks.canMove
import org.joml.Vector3f

/**
 * The trails of every mesh with [RenderComponent.receiveTrails], seen from above in world x and z: a groove goes on
 * from one mesh to the next. Where two such meshes lie over each other, both show the trails of either.
 */
class MeshTrails {
    val store = TrailStore()

    /** Game time in seconds, for fading. */
    var time = 0f
        private set

    val overBudget: Boolean get() = store.bytes > store.budgetBytes

    private var stamping: SurfaceType = SurfaceTypes.DEFAULT
    private val lookup = TrailSurfaceLookup { _, _ -> stamping }
    private val sink = TrailStampSink { ax, az, bx, bz, radius, strength, kind ->
        store.stamp(ax, az, bx, bz, radius, strength, kind, time, lookup)
    }

    /** Null when [surface] takes no trails. Good until the next call. */
    fun sinkOn(surface: SurfaceType): TrailStampSink? {
        if (surface.deform == SurfaceDeform.NONE) return null
        stamping = surface
        return sink
    }

    fun update(dt: Float, decay: TrailDecay) {
        time += dt
        if (store.tileCount > 0) store.decay(time, decay, DECAY_TILES_PER_UPDATE)
    }

    /** [foci] are world x, z pairs. Frees more than needed, so a full store does not sort its tiles at every stamp. */
    fun enforceBudget(foci: FloatArray, count: Int): Int =
        store.enforceBudget(foci, count, store.budgetBytes - BUDGET_SLACK_BYTES)

    fun snapshot(scene: Scene): ByteArray = TrailStateService.snapshot(scene.guid, fingerprint(scene), store)

    /** Without a [section], or when the meshes changed since it was written, there are no trails. */
    fun restore(section: ByteArray?, scene: Scene) {
        store.clear()
        time = 0f
        if (section == null || !TrailStateService.restore(section, store, fingerprint(scene))) return
        store.forEachTile { time = maxOf(time, it.lastStamp, it.lastDecay) }
    }

    companion object {
        /** A tile in a full store is looked at every 4 s; fading goes by the time passed. */
        private const val DECAY_TILES_PER_UPDATE = 4
        private const val BUDGET_SLACK_BYTES = 1024L * 1024

        /** Whether [go] itself has a mesh that asks for trails and can keep them: it stays in place and is opaque. */
        fun asks(go: GameObject): Boolean {
            val render = go.getComponent<RenderComponent>() ?: return false
            return render.enabled && render.receiveTrails && !isBlended(render) && !canMove(go)
        }

        /**
         * The first reason why [RenderComponent.receiveTrails] has no effect on [go], or null.
         * @param shows whether the material shader of that reference draws trails
         */
        fun obstacle(go: GameObject, shows: (String) -> Boolean): TrailObstacle? {
            val render = go.getComponent<RenderComponent>() ?: return null
            return when {
                !isTouched(go) -> TrailObstacle.COLLIDER
                SurfaceQueries.surfaceOfMesh(go).deform == SurfaceDeform.NONE -> TrailObstacle.SURFACE
                canMove(go) -> TrailObstacle.MOVES
                isBlended(render) -> TrailObstacle.SEE_THROUGH
                render.material?.shader?.let(shows) == false -> TrailObstacle.SHADER
                else -> null
            }
        }

        /** A rigid body alone does not count: it is a unit box, whatever the mesh. */
        private fun isTouched(go: GameObject): Boolean =
            go.getComponent<RigidBody3D>() != null && go.components.any { it is Collider3D }

        private fun isBlended(render: RenderComponent): Boolean =
            (render.material ?: render.model?.mesh?.firstOrNull()?.material)?.alphaMode == AlphaMode.BLEND

        /** Of the place and model of the meshes that ask, in any order; their matrices need not be computed yet. */
        private fun fingerprint(root: GameObject): Long {
            var sum = 0L
            fun walk(go: GameObject) {
                if (asks(go)) sum += hash(go)
                go.children.forEach(::walk)
            }
            walk(root)
            return sum
        }

        private fun hash(go: GameObject): Long {
            var h = go.getComponent<RenderComponent>()?.model?.path.hashCode().toLong()
            fun mix(v: Vector3f) {
                for (i in 0..2) h = h * 1_000_003L + (v[i] + 0f).toRawBits()
            }
            var node: GameObject? = go
            while (node != null) {
                node.getComponent<Transform>()?.let {
                    mix(it.translation)
                    mix(it.rotation)
                    mix(it.scale)
                }
                node = node.parent
            }
            return h
        }
    }
}
