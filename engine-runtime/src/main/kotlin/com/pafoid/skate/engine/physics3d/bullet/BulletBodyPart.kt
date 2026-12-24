package com.pafoid.skate.engine.physics3d.bullet

import com.pafoid.skate.engine.ecs.GameObject

/** User object of a Bullet body that is a part of [owner]'s character or body (a ragdoll bone). */
internal class BulletBodyPart(val owner: GameObject, val handle: BulletRigidBodyHandle)
