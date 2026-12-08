package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.FootIkComponent
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.ecs.components.characterAnimationOf
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.environment.Submersion
import com.pafoid.skate.engine.environment.WaterQueries
import com.pafoid.skate.engine.environment.WaterSample
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.CharacterMotion
import com.pafoid.skate.engine.gameplay.WaterResponse
import com.pafoid.skate.engine.events.BreathChanged
import com.pafoid.skate.engine.events.SwimDived
import com.pafoid.skate.engine.events.SwimSurfaced
import com.pafoid.skate.engine.animation.RootBone
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.traversal.AnimationClipSource
import com.pafoid.skate.engine.gameplay.swim.SwimBreath
import com.pafoid.skate.engine.gameplay.swim.SwimInput
import com.pafoid.skate.engine.gameplay.swim.SwimMotion
import com.pafoid.skate.engine.gameplay.swim.SwimState
import com.pafoid.skate.engine.gameplay.swim.SwimStep
import com.pafoid.skate.engine.gameplay.swim.SwimWater
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.render.particles.DustPresets
import com.pafoid.skate.engine.render.particles.SurfaceParticles
import org.joml.Vector3f
import kotlin.reflect.KClass

/**
 * Swimming of player characters (GPL-29 slice g1). For each player whose `PlayerController.waterResponse` is
 * [WaterResponse.SWIM] and that has a [SwimComponent], measures how deep its body is in the water ([WaterQueries]) and
 * runs [SwimStep] before on-foot movement. While it swims:
 *
 * - the body's gravity scale is 0 (the previous one comes back when it leaves the water);
 * - the swim's full velocity goes to the [com.pafoid.skate.engine.ecs.components.MotionIntent] (with its vertical
 *   part), so [LocomotionSystem] leaves the character alone and [CharacterMotionSystem] applies it;
 * - the animation is asked for the state's clip, with the `swimSpeed` (0..1) and `swimPitch` (degrees) parameters;
 * - foot IK is suspended;
 * - the breath drains while the head is under water and refills out of it ([SwimBreath], GPL-68), with
 *   [BreathChanged] events; out of breath, the swimmer bails and respawns ([outOfBreath]).
 *
 * - entering and leaving the water (GPL-69): wading in and out uses the gap between the enter and exit shares; a
 *   running jump into deep water dives in along `swim_dive_in`'s root movement ([com.pafoid.skate.engine.gameplay.swim.SwimDive]);
 *   [SwimSurfaced] and [SwimDived] are published once per change, and entering or leaving at `splashSpeed` or more
 *   bursts a [splash] at the surface. Climbing out at an edge is [TraversalSystem]'s (a jump at the surface).
 *
 * A character in a parkour move does not swim. A rider whose feet touch water deep enough to swim in (GPL-72: a board
 * floats, so its rider is never chest deep) is dropped off its mount (`MountRiderComponent.mounted` cleared), which floats where it fell until recalled (GPL-71).
 */
class SwimSystem(
    private val cameraManager: CameraManager?,
    private val inputSample: InputSampleSystem?,
    private val waterQueries: () -> WaterQueries?,
    private val waveTime: (() -> Float)? = null,
    /** Where [BreathChanged] goes (the HUD meter, sounds). */
    private val events: EventSystem? = null,
    /** Bails and respawns a swimmer out of breath whatever its water response ([RespawnSystem.forceBail]). */
    private val outOfBreath: ((GameObject) -> Unit)? = null,
    /** Bursts water at a point on the surface (the `water_splash` particles) when a body enters or leaves fast. */
    private val splash: ((Vector3f) -> Unit)? = null,
) : System(priority = ExecutionPriority.DEFAULT) {

    override val runsAfter: List<KClass<out System>> get() = listOf(RespawnSystem::class, InputSampleSystem::class, TraversalSystem::class)
    override val runsBefore: List<KClass<out System>> get() =
        listOf(LocomotionSystem::class, CharacterMotionSystem::class, CharacterAnimationSystem::class, FootIkSystem::class)

    private val swimmers = query(
        SwimComponent::class, PlayerController::class, InputStateComponent::class, GroundStateComponent::class,
        IPhysicsBody3D::class, topLevelOnly = true,
    )
    private val submersion = Submersion()
    private val sample = WaterSample()
    private val water = SwimWater()
    private val feet = Vector3f()
    private val center = Vector3f()

    override fun update(dt: Float) {
        if (!scene.isRunning) return
        val queries = waterQueries()
        val t = waveTime?.invoke() ?: scene.getComponent<EnvironmentComponent>()?.runtime?.animationTime ?: 0f
        swimmers.forEach { go ->
            val c = go.getComponent<SwimComponent>() ?: return@forEach
            val body = CharacterBodies.of(go) ?: return@forEach
            val controller = go.getComponent<PlayerController>()
            val input = go.getComponent<InputStateComponent>() ?: return@forEach
            val ground = go.getComponent<GroundStateComponent>() ?: return@forEach
            val rider = go.getComponent<MountRiderComponent>()?.takeIf { it.enabled }
            val swims = c.enabled && controller?.enabled == true && controller.waterResponse == WaterResponse.SWIM &&
                go.getComponent<TraversalComponent>()?.active != true
            if (swims && rider?.mounted == true) {
                // GPL-71 (GPL-29 §6B): riding into deep water drops the rider off; the mount floats where it fell.
                CharacterBodies.feet(body, ground.footOffset, feet)
                if (queries != null && queries.sample(feet.x, feet.z, t, sample) &&
                    SwimStep.ridesIntoDeepWater(c, feet.y - sample.surfaceY, sample.surfaceY - sample.floorY)
                ) rider.mounted = false
            }
            val allowed = swims && rider?.mounted != true
            if (!allowed && !c.active) {
                breathe(go, c, headUnder = false, dt)
                return@forEach
            }

            measure(queries, body, ground.footOffset, c, t)
            // GPL-68 (§6A): the head under water drains the breath (a wave over it too), out of it refills it.
            if (breathe(go, c, water.present && water.headDepth > 0f, dt) <= 0f && allowed) outOfBreath?.invoke(go)
            val character = cameraManager?.let { CharacterInputs.build(input, ground, body, it.camera, inputSample, rider) }
            if (c.diveClip == null) c.diveClip = diveClip(go)
            val swimInput = SwimInput(
                move = character?.move ?: input.moveDirection,
                sprint = character?.sprint ?: false,
                jumpHeld = character?.jumpHeld ?: false,
                jumpPressed = character?.jumpPressed ?: input.jumpPressed,
                crouchHeld = character?.crouch ?: false,
                cameraForward = character?.cameraForward ?: Vector3f(0f, 0f, -1f),
                cameraRight = character?.cameraRight ?: Vector3f(1f, 0f, 0f),
                allowed = allowed,
                bodyVelocity = CharacterBodies.velocity(body),
            )
            val before = c.state
            val speed = maxOf(c.velocity.length(), swimInput.bodyVelocity.length())
            val motion = SwimStep.update(c, swimInput, water, dt)
            if (motion.changed) announce(go, c, before, motion.state, speed)
            apply(go, c, body, motion)
        }
    }

    /** [SwimSurfaced], [SwimDived] and splashes for a change from [before] to [after]. */
    private fun announce(go: GameObject, c: SwimComponent, before: SwimState, after: SwimState, speed: Float) {
        val wasUnder = before.underwater || before == SwimState.DIVE_IN
        when {
            after == SwimState.DIVE || after == SwimState.DIVE_IN -> events?.publish(SwimDived(go, after == SwimState.DIVE_IN))
            wasUnder && after.atSurface -> events?.publish(SwimSurfaced(go))
        }
        val entering = before == SwimState.NONE
        val leaving = after == SwimState.NONE
        val fast = c.splashSpeed > 0f && speed >= c.splashSpeed
        if ((entering || leaving) && water.present && (fast || after == SwimState.DIVE_IN)) {
            splash?.invoke(Vector3f(center.x, water.surfaceY, center.z))
        }
    }

    /** The dive-in's root movement from the character's `swim_dive_in` clip, if its Animator has one. */
    private fun diveClip(go: GameObject) = AnimationClipSource(
        clips = { go.getComponent<Animator>()?.animations ?: emptyList() },
        root = {
            val skeleton = go.getComponent<SkeletonComponent>()?.pose?.skeleton
            if (skeleton == null) null else go.getComponent<Animator>()?.rootBone(skeleton) ?: RootBone.resolve(skeleton)
        },
        scale = { go.getComponent<Transform>()?.scale?.y ?: 1f },
    ).clip(DIVE_IN_CLIP, loop = false)

    /** Advances [c]'s breath and publishes [BreathChanged] when due; returns the share left. */
    private fun breathe(go: GameObject, c: SwimComponent, headUnder: Boolean, dt: Float): Float {
        val fraction = SwimBreath.step(c, headUnder, dt)
        if (SwimBreath.publishes(c.publishedBreath, fraction, c.breathWarning)) {
            c.publishedBreath = fraction
            events?.publish(BreathChanged(go, fraction, SwimBreath.warns(c, fraction)))
        }
        return fraction
    }

    private fun measure(queries: WaterQueries?, body: IPhysicsBody3D, footOffset: Float, c: SwimComponent, t: Float) {
        CharacterBodies.feet(body, footOffset, feet)
        val radius = c.bodyRadius
        val cylinder = (c.bodyHeight - 2f * radius).coerceAtLeast(0f)
        center.set(feet).add(0f, c.bodyHeight / 2f, 0f)
        if (queries == null || !queries.submersion(center, radius, cylinder, t, submersion)) {
            water.set(false, 0f, 0f)
            return
        }
        if (queries.sample(center.x, center.z, t, sample)) {
            water.set(true, submersion.fraction, submersion.headDepth, sample.flow, sample.surfaceY - sample.floorY, sample.surfaceY)
        } else {
            water.set(true, submersion.fraction, submersion.headDepth, surfaceY = center.y + submersion.centerDepth)
        }
    }

    private fun apply(go: GameObject, c: SwimComponent, body: IPhysicsBody3D, motion: SwimMotion) {
        val footIk = go.getComponent<FootIkComponent>()
        if (motion.state == SwimState.NONE) {
            if (motion.changed) {
                restoreGravity(c, body)
                footIk?.suspended = false
            }
            return
        }
        if (c.savedGravityScale.isNaN()) {
            c.savedGravityScale = gravityScaleOf(body) ?: 1f
        }
        setGravityScale(body, 0f)
        footIk?.suspended = true

        val v = motion.velocity ?: Vector3f()
        CharacterInputs.intentOf(go).set(CharacterMotion(
            state = motion.state.name,
            horizontalVelocity = Vector3f(v.x, 0f, v.z),
            targetYaw = motion.targetYaw,
            yawRate = motion.yawRate,
            verticalVelocity = v.y,
        ))
        val animation = characterAnimationOf(go)
        animation.request(CharacterMotion(motion.state.name, animation = c.animationOf(motion.state)))
        animation.setFloat(SWIM_SPEED, motion.speed)
        animation.setFloat(SWIM_PITCH, motion.pitch)
    }

    private fun restoreGravity(c: SwimComponent, body: IPhysicsBody3D) {
        if (c.savedGravityScale.isNaN()) return
        setGravityScale(body, c.savedGravityScale)
        c.savedGravityScale = Float.NaN
    }

    companion object {
        /** Animation parameter: swim speed as a share of the state's top speed (0..1). */
        const val SWIM_SPEED = "swimSpeed"
        /** Animation parameter: body pitch in degrees (+ nose up). */
        const val SWIM_PITCH = "swimPitch"
        /** The particles of a splash (REN-64), a key of `SurfaceParticles`. */
        const val SPLASH_PARTICLES = "water_splash"

        /**
         * Makes [SPLASH_PARTICLES] a `DustPresets` burst (kept if a game replaced it) and returns its key, for
         * `DestructionDustSystem.burst`.
         */
        fun splashPreset(): String {
            SurfaceParticles.of(SPLASH_PARTICLES)?.let { DustPresets.presets.putIfAbsent(SPLASH_PARTICLES, it) }
            return SPLASH_PARTICLES
        }

        /** The clip whose root movement a dive-in follows (GPL-69). */
        const val DIVE_IN_CLIP = "swim_dive_in"

        fun gravityScaleOf(body: IPhysicsBody3D): Float? = when (body) {
            is RigidBody3D -> body.gravityScale
            is CharacterBody3D -> body.gravityScale
            else -> null
        }

        fun setGravityScale(body: IPhysicsBody3D, scale: Float) {
            when (body) {
                is RigidBody3D -> if (body.gravityScale != scale) body.gravityScale = scale
                is CharacterBody3D -> if (body.gravityScale != scale) body.gravityScale = scale
                else -> Unit
            }
        }
    }
}
