package com.pafoid.skate.engine.ecs.replay

import com.pafoid.skate.engine.attachComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent

internal fun entity(name: String, x: Float = 0f, parent: GameObject? = null): GameObject {
    val go = GameObject(name)
    go.attachComponent(Transform().also { it.translation.set(x, 0f, 0f); it.init(go) })
    parent?.addChild(go)
    return go
}

internal val GameObject.transform: Transform
    get() = requireNotNull(getComponent<Transform>()) { "$name has no Transform" }

internal fun sceneWith(vararg objects: GameObject): Scene = Scene("Replay").apply { objects.forEach { addChild(it) } }
