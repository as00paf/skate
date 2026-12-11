package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.MotionIntent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.gameplay.CharacterInput
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.MountMath
import com.pafoid.skate.engine.gameplay.STANDARD_GRAVITY
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import org.joml.Vector2f
import org.joml.Vector3f

/** Builds the per-frame [CharacterInput] of a character from its components (shared by the motion systems, GPL-40c). */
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
        return CharacterInput(
            move = Vector2f(input.moveDirection),
            digitalMove = input.digitalMove,
            sprint = input.sprintPressed,
            jumpPressed = input.jumpPressed,
            jumpHeld = input.jumpHeld,
            mountPressed = input.mountPressed,
            mountDistance = rider?.mountDistance ?: Float.NaN,
            crouch = input.crouchPressed,
            crouched = (body as? CharacterBody3D)?.isCrouched == true,
            grounded = MountMath.grounded(ground.ground, rider?.mounted == true, rider?.hoverHeight ?: 0f, ground.groundedDistance),
            horizontalSpeed = speed,
            verticalSpeed = velocity.y,
            horizontalVelocity = Vector2f(velocity.x, velocity.z),
            gravity = gravity,
            groundTag = ground.groundTag,
            velocityYaw = if (speed > MIN_HEADING_SPEED) kotlin.math.atan2(velocity.x, velocity.z) else Float.NaN,
            yaw = MotionMath.yawOfRotation(body.getRotation()),
            // An AI's move is in world axes (INP-25): x along +X, y along +Z, whatever the camera.
            cameraForward = if (input.worldMove) Vector3f(0f, 0f, 1f) else Vector3f(camera.camForward),
            cameraRight = if (input.worldMove) Vector3f(1f, 0f, 0f) else Vector3f(camera.camRight),
            faceYaw = faceYaw,
            actions = inputSample?.actionsFor(input) ?: InputSampleSystem.readOnlyActions(input),
        )
    }

    /** [go]'s [MotionIntent], added when missing (it is runtime-only data). */
    fun intentOf(go: GameObject): MotionIntent = go.getComponent<MotionIntent>() ?: MotionIntent().also { go.addComponent(it) }
}
