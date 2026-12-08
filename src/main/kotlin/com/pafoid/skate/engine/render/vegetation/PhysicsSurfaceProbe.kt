package com.pafoid.skate.engine.render.vegetation

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.Collider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import org.joml.Vector3f

/**
 * `MESH` placement (REN-29 §4.6): vertical rays through the physics world. Only static surfaces count: hits on
 * dynamic or kinematic bodies and on characters are skipped (the ray goes on through them), as are hits facing down.
 * [SurfaceHitMode.TOP] keeps the first remaining hit, [SurfaceHitMode.ALL] keeps every one (multi-level structures).
 * Slopes are the placer's job.
 */
class PhysicsSurfaceProbe(private val queries: ScenePhysicsQueries) : SurfaceProbe {
    private val from = Vector3f()
    private val to = Vector3f()

    override fun castDown(x: Float, z: Float, top: Float, bottom: Float, layerMask: Int, mode: SurfaceHitMode, out: SurfaceHits) {
        out.clear()
        from.set(x, top, z)
        to.set(x, bottom, z)
        for (hit in queries.raycastAll(from, to, layerMask)) {
            if (hit.normal.y <= 0f || !isStaticSurface(hit.gameObject)) continue
            out.add(hit.point.y, hit.normal.x, hit.normal.y, hit.normal.z)
            if (mode == SurfaceHitMode.TOP) return
        }
    }

    companion object {
        /** True when vegetation may stand on [go]: a static body, never a character. */
        fun isStaticSurface(go: GameObject?): Boolean {
            if (go == null) return true
            if (go.getComponent<CharacterBody3D>() != null) return false
            val rb = go.getComponent<RigidBody3D>() ?: return true
            // The motion type rule of BodyDescription.of, without building the shapes
            return rb.bodyType == BodyType.Static || go.components.any { it is Collider3D && it.staticOnly } ||
                (rb.bodyType == BodyType.Dynamic && rb.mass <= 0f)
        }
    }
}
