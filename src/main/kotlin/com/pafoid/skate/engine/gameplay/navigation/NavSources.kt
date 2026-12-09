package com.pafoid.skate.engine.gameplay.navigation

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.Collider3D
import com.pafoid.skate.engine.ecs.components.ComponentSettings
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType

/** What a navigation bake reads from a scene: its static colliders, and a hash of them for staleness. */
object NavSources {

    /**
     * True when [go] is part of the static level: a collider whose body (its own or the nearest ancestor's) is static,
     * or a collider with no body at all. Dynamic and kinematic bodies and characters are not.
     */
    fun isStatic(go: GameObject?): Boolean {
        var node = go ?: return false
        while (true) {
            if (node.getComponent<CharacterBody3D>() != null) return false
            node.getComponent<RigidBody3D>()?.let { return it.bodyType == BodyType.Static }
            node = node.parent ?: return true
        }
    }

    /** Hash of [settings] and every static collider under [root] (its kind, settings and world transform). */
    fun hash(root: GameObject, settings: NavBakeSettings): Long {
        var h = settings.hashCode().toLong()
        fun walk(go: GameObject) {
            val shapes = go.components.filter { it is Collider3D || it is TerrainComponent }
            if (shapes.isNotEmpty() && isStatic(go)) {
                shapes.forEach { h = h * HASH_PRIME + it.javaClass.name.hashCode() + ComponentSettings.of(it).hashCode() }
                h = h * HASH_PRIME + (go.getComponent<Transform>()?.worldMatrix?.hashCode() ?: 0)
            }
            go.children.forEach(::walk)
        }
        walk(root)
        return h
    }
}

private const val HASH_PRIME = 1_000_003L
