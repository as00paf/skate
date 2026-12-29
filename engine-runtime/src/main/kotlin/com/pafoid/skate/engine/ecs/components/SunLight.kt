package com.pafoid.skate.engine.ecs.components

import org.joml.Vector3f

/** The light the day/night cycle or a replay shows in place of a sun's saved one. */
class SunLight {
    val direction = Vector3f()
    val color = Vector3f()
    var intensity = 0f
}
