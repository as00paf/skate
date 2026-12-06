package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.EcsChanges
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.camera.SpotCameraTuning
import com.pafoid.skate.engine.gameplay.camera.SpotFollow
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f
import kotlin.reflect.KClass

/**
 * Spot cameras that follow a rider: the camera named [SpotCameraTuning.cameraName] stands at the object tagged
 * [SpotCameraTuning.spotTag] nearest the rider (one spot per park zone), then follows the rider from that side
 * ([SpotFollow]) and keeps aiming at them. Entering another zone cuts to its spot. The rider is the first object with
 * a [riderType] component and a [Transform]; [tuningOf] reads its tuning (null: no spot camera). Runs while the scene
 * plays, after the rider has moved.
 */
class SpotCameraSystem(
    riderType: KClass<out Component>,
    private val tuningOf: (GameObject) -> SpotCameraTuning?,
) : System() {
    override val phase = SystemPhase.LATE_UPDATE
    override val runsAfter = listOf(MountFollowSystem::class)
    override val runsBefore = listOf(TransformSystem::class)

    private val riders = query(riderType, Transform::class)
    private var spots: List<GameObject> = emptyList()
    private var spotsVersion = -1L
    private var currentSpot: GameObject? = null

    /** The spot the camera films from now (null before the first frame or without spots). */
    val spot: GameObject? get() = currentSpot

    override fun init(scene: Scene) {
        super.init(scene)
        spotsVersion = -1L
        currentSpot = null
    }

    override fun update(dt: Float) {
        if (!scene.isRunning || scene.isPaused) return
        val rider = riders.entities.firstOrNull() ?: return
        val tuning = tuningOf(rider) ?: return
        val camera = scene.findFirstByName(tuning.cameraName)?.getComponent<Transform>() ?: return
        val target = rider.getComponent<Transform>()?.translation ?: return
        if (spotsVersion != EcsChanges.version) {
            spotsVersion = EcsChanges.version
            spots = scene.findByTag(tuning.spotTag)
        }
        val positions = spots.map { Vector3f(it.getComponent<Transform>()?.translation ?: Vector3f()) }
        val index = SpotFollow.nearest(positions, target)
        if (index < 0) return
        val goal = SpotFollow.desired(positions[index], target, tuning.minDistance, tuning.maxDistance)
        if (spots[index] !== currentSpot) {
            currentSpot = spots[index]
            camera.translation.set(goal)
        } else {
            SpotFollow.ease(camera.translation, goal, tuning.followSharpness, dt)
        }
        camera.lookAt(Vector3f(target).add(0f, tuning.aimHeight, 0f))
    }
}
