package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.MotionIntent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.CharacterInput
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.MountMath
import com.pafoid.skate.engine.gameplay.STANDARD_GRAVITY
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Vector2f
import org.joml.Vector3f
import kotlin.math.atan2

/** Shared by the motion systems. */
internal object CharacterInputs {

    private const val MIN_HEADING_SPEED = 0.5f

    fun build(
        input: InputStateComponent,
        ground: GroundStateComponent,
        body: IPhysicsBody3D,
        camera: CameraComponent,
        inputSample: InputSampleSystem?,
        rider: MountRiderComponent? = null,
        faceYaw: Float = Float.NaN,
        gravity: Float = STANDARD_GRAVITY,
    ): CharacterInput {
        val velocity = CharacterBodies.velocity(body)
        val speed = Vector2f(velocity.x, velocity.z).length()
        val mounted = rider?.raisedByMount == true
        val stands = MountMath.grounded(ground.ground, mounted, rider?.hoverHeight ?: 0f, ground.groundedDistance)
        return CharacterInput(
            move = Vector2f(input.moveDirection),
            deviceMove = input.sampledLocally,
            digitalMove = input.digitalMove,
            sprint = input.sprintPressed,
            jumpPressed = input.jumpPressed,
            jumpHeld = input.jumpHeld,
            mountPressed = input.mountPressed,
            mountDistance = rider?.mountDistance ?: Float.NaN,
            crouch = input.crouchPressed,
            crouched = (body as? CharacterBody3D)?.isCrouched == true,
            grounded = (!mounted && ground.isSettling) || stands,
            horizontalSpeed = if (mounted) rider.surface.speed(velocity) else speed,
            verticalSpeed = velocity.y,
            horizontalVelocity = Vector2f(velocity.x, velocity.z),
            gravity = gravity,
            frictionless = body is CharacterBody3D && ground.ground.walkable,
            groundNormal = Vector3f(if (mounted && stands) ground.ground.normal else WORLD_UP),
            linearDamping = (body as? RigidBody3D)?.linearDamping ?: 0f,
            groundTag = ground.groundTag,
            grindEdge = ground.grindEdge,
            landingIn = ground.landingIn,
            velocityYaw = if (speed > MIN_HEADING_SPEED) atan2(velocity.x, velocity.z) else Float.NaN,
            yaw = MotionMath.yawOfRotation(body.getRotation()),
            feet = body.getWorldPosition(),
            cameraForward = if (input.worldMove) Vector3f(0f, 0f, 1f) else Vector3f(camera.camForward),
            cameraRight = if (input.worldMove) Vector3f(1f, 0f, 0f) else Vector3f(camera.camRight),
            faceYaw = faceYaw,
            actions = inputSample?.actionsFor(input) ?: InputSampleSystem.readOnlyActions(input),
        )
    }

    /** The scene's gravity strength times [body]'s own gravity scale. */
    fun gravityOn(scene: Scene, body: IPhysicsBody3D): Float {
        val world = scene.getComponent<ScenePhysicsComponent>()?.gravity?.length() ?: STANDARD_GRAVITY
        val scale = when (body) {
            is RigidBody3D -> body.gravityScale
            is CharacterBody3D -> body.gravityScale
            else -> 1f
        }
        return world * scale
    }

    /** Added when missing: it is runtime-only data. */
    fun intentOf(go: GameObject): MotionIntent = go.getComponent<MotionIntent>() ?: MotionIntent().also { go.addComponent(it) }
}
