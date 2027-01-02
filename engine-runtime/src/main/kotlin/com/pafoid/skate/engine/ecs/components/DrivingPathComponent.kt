package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.gameplay.vehicle.DrivingLine
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.WorldPose
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Vector3f
import kotlin.jvm.Transient as JvmTransient

/** The middle of a road for [VehicleDriverComponent]: a smooth line through this object's children, in their order. */
@Serializable
class DrivingPathComponent(
    var loop: Boolean = true,
    /** From the line to the edge of the road, in metres. */
    @Range(min = 0.5, max = 100.0, step = 0.1) var halfWidth: Float = 5f,
) : Component() {
    /** As of the last [refresh]; null before the first one and with too few points. */
    @Transient @JvmTransient
    var line: DrivingLine? = null
        private set

    @Transient @JvmTransient
    private var points: List<Vector3f> = emptyList()

    /** Makes [line] again when a point or [loop] has changed. */
    fun refresh() {
        val path = gameObject ?: return
        val origin = WorldPose.of(path)
        val pose = WorldPose()
        val now = path.children.mapNotNull { child ->
            child.getComponent<Transform>()?.let { Vector3f(pose.set(origin).then(it).position) }
        }
        if (now == points && line?.loop == loop) return
        points = now
        line = DrivingLine.through(now, loop)
    }

    override fun reset() {
        line = null
        points = emptyList()
    }
}
