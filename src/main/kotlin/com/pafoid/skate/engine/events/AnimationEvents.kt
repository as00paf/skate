package com.pafoid.skate.engine.events

import com.pafoid.skate.engine.ecs.GameObject

data class AnimationEvent(
    val gameObject: GameObject,
    val name: String,
    val state: String,
) : Event("animation.event")
