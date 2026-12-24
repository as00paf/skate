package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.ecs.EcsChanges
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f

/** Tells whether [go]'s Transform, or one of its parents', was written since the last [record]. */
internal class TransformWatch(private val go: GameObject) {
    private var chain: List<Transform> = emptyList()
    private var chainVersion = -1L
    private var seen = FloatArray(0)

    fun record() {
        if (chainVersion != EcsChanges.version) {
            chain = transforms()
            chainVersion = EcsChanges.version
            if (seen.size != chain.size * VALUES) seen = FloatArray(chain.size * VALUES)
        }
        chain.forEachIndexed { i, t ->
            store(t.translation, i * VALUES)
            store(t.rotation, i * VALUES + 3)
            store(t.scale, i * VALUES + 6)
        }
    }

    /** False before the first [record], and for an object that got another parent: that alone does not move it. */
    fun isEdited(): Boolean {
        if (chainVersion != EcsChanges.version && !sameChain(transforms())) return false
        return chain.indices.any { differs(chain[it], it * VALUES) }
    }

    private fun differs(t: Transform, at: Int): Boolean =
        differs(t.translation, at) || differs(t.rotation, at + 3) || differs(t.scale, at + 6)

    private fun transforms(): List<Transform> =
        generateSequence(go) { it.parent }.takeWhile { it !is Scene }
            .mapNotNull { it.getComponent<Transform>() }
            .toList()

    private fun sameChain(other: List<Transform>): Boolean =
        other.size == chain.size && other.indices.all { other[it] === chain[it] }

    private fun store(v: Vector3f, at: Int) {
        seen[at] = v.x
        seen[at + 1] = v.y
        seen[at + 2] = v.z
    }

    private fun differs(v: Vector3f, at: Int): Boolean =
        isNew(v.x, seen[at]) || isNew(v.y, seen[at + 1]) || isNew(v.z, seen[at + 2])

    private fun isNew(value: Float, was: Float) = value != was && value.isFinite()

    private companion object {
        /** Position, Euler rotation and scale. */
        const val VALUES = 9
    }
}
