package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.EcsChanges
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneChecks
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority

/** Each warning is reported once while it stays; fixing it and making the mistake again reports it again. */
class SceneCheckSystem(private val warn: (String) -> Unit) : System(priority = ExecutionPriority.LATE) {
    override val runsInEditMode: Boolean get() = true

    override val runsWhilePaused: Boolean get() = true

    /** Objects with an Ocean (disabled ones too): the full check only runs when there could be two. */
    private val oceans = query(OceanComponent::class, includeDisabled = true)
    private var checkedVersion = -1L
    private var reported: Set<String> = emptySet()

    override fun init(scene: Scene) {
        super.init(scene)
        checkedVersion = -1L
        reported = emptySet()
    }

    override fun update(dt: Float) {
        val version = EcsChanges.version
        if (version == checkedVersion) return
        checkedVersion = version
        val possible = oceans.entities.size >= 2
        val current = if (possible) SceneChecks.warnings(scene).toSet() else emptySet()
        (current - reported).forEach(warn)
        reported = current
    }
}
