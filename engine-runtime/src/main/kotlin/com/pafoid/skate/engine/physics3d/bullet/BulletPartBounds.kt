package com.pafoid.skate.engine.physics3d.bullet

import com.jme3.bounding.BoundingBox
import com.jme3.bullet.PhysicsSpace
import com.jme3.math.Vector3f

/**
 * Bullet moves a body's query bounds only in a step, and ragdoll bones follow the animation after it, so a query could
 * pass through a fast limb. Parts that left their bounds are re-inserted before the next query, which refreshes them.
 */
internal class BulletPartBounds(private val space: PhysicsSpace) {
    private val moved = LinkedHashMap<BulletRigidBodyHandle, BoundingBox>()
    private val now = BoundingBox()
    private val nowMin = Vector3f()
    private val nowMax = Vector3f()
    private val oldMin = Vector3f()
    private val oldMax = Vector3f()

    /** Before the part gets a new pose. */
    fun beforeMove(part: BulletRigidBodyHandle) {
        if (part !in moved) moved[part] = part.body.boundingBox(BoundingBox())
    }

    fun refresh() {
        moved.forEach { (part, bounds) ->
            val body = part.body
            if (!body.isInWorld || !hasLeft(bounds, body.boundingBox(now))) return@forEach
            space.remove(body)
            space.add(body)
            body.boundingBox(bounds)
        }
    }

    /** A step refreshes the bounds of every moving body. */
    fun onStep() = moved.clear()

    private fun hasLeft(old: BoundingBox, new: BoundingBox): Boolean {
        old.getMin(oldMin)
        old.getMax(oldMax)
        new.getMin(nowMin)
        new.getMax(nowMax)
        return nowMin.x < oldMin.x - SLACK || nowMin.y < oldMin.y - SLACK || nowMin.z < oldMin.z - SLACK ||
            nowMax.x > oldMax.x + SLACK || nowMax.y > oldMax.y + SLACK || nowMax.z > oldMax.z + SLACK
    }

    private companion object {
        /** Bullet keeps its bounds this much larger than the shape. */
        const val SLACK = 0.02f
    }
}
