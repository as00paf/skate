package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import org.joml.Vector3f

/** The world a character probes: what its rays see, and its own body, which they skip. */
class Probe(val queries: ScenePhysicsQueries, val layerMask: Int = ALL_LAYERS, val exclude: IPhysicsBody3D? = null) {
    fun ray(from: Vector3f, to: Vector3f): PhysicsHit? = queries.raycast(from, to, layerMask, exclude)
}
