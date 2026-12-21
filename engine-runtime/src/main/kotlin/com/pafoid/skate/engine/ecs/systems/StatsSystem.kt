package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.components.StatsComponent
import com.pafoid.skate.engine.getComponent

/** Publishes `StatChanged` and expires timed modifiers. */
class StatsSystem(private val events: EventSystem) : System() {
    override val runsInEditMode: Boolean get() = true

    private val withStats = query(StatsComponent::class)

    override fun update(dt: Float) {
        withStats.forEach { go ->
            val stats = go.getComponent<StatsComponent>()?.takeIf { it.enabled } ?: return@forEach
            stats.publisher = events::publish
            stats.set.update(dt)
        }
    }
}
