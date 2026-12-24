package com.pafoid.skate.engine.render.marks

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType

/** False once [go] or a parent broke or left the scene. A broken prop may stay in the scene, invisible. */
internal fun keepsMarks(go: GameObject): Boolean {
    var node: GameObject? = go
    while (node != null && node !is Scene) {
        if (node.isDead || node.getComponent<DestructibleComponent>()?.broken == true) return false
        node = node.parent
    }
    return node != null
}

/** True when [go] or a parent is a body that forces or scripts move. A dynamic body without mass never moves. */
internal fun canMove(go: GameObject): Boolean {
    var node: GameObject? = go
    while (node != null) {
        if (node.getComponent<RigidBody3D>()?.let(::moves) == true) return true
        node = node.parent
    }
    return false
}

private fun moves(body: RigidBody3D): Boolean = when (body.bodyType) {
    BodyType.Static -> false
    BodyType.Kinematic -> true
    BodyType.Dynamic -> body.mass > 0f
}
