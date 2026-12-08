package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.animation.AnimationUpdateGate
import com.pafoid.skate.engine.animation.AnimationVisibility
import com.pafoid.skate.engine.animation.RootBone
import com.pafoid.skate.engine.animation.RootDelta
import com.pafoid.skate.engine.animation.RootMotion
import com.pafoid.skate.engine.animation.RootMotionSettings
import com.pafoid.skate.engine.animation.ik.CarryArm
import com.pafoid.skate.engine.animation.ik.CarrySide
import com.pafoid.skate.engine.animation.ik.IkDebugDraw
import com.pafoid.skate.engine.animation.ik.IkDebugSink
import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.graph.AnimationStateMachine
import com.pafoid.skate.engine.animation.graph.BoneTilts
import com.pafoid.skate.engine.animation.graph.Pose
import com.pafoid.skate.engine.animation.graph.blendPosesMasked
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.events.AnimationEvent
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WarpTarget
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.utils.SkeletonMath
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.IdentityHashMap

class AnimationSystem(
    /** Null disables visibility and distance LOD (everything updates every frame). */
    var visibility: AnimationVisibility? = null,
    /** When set, controller event markers are published as [AnimationEvent]s. */
    var eventSystem: EventSystem? = null,
) : System(priority = ExecutionPriority.DEFAULT) {

    /** Receives IK debug lines (world space) when [drawIkDebug] is on; wired to the renderer's debug drawer by the engine. */
    var ikDebugSink: IkDebugSink? = null
    var drawIkDebug: Boolean = false

    private val animated = query(Animator::class, SkeletonComponent::class, topLevelOnly = true)
    private val gates = IdentityHashMap<SkeletonComponent, AnimationUpdateGate>()
    private val maskPoses = IdentityHashMap<SkeletonComponent, Pair<Pose, Pose>>()
    private val tmpCenter = Vector3f()
    private val tmpViewer = Vector3f()
    private val tmpScale = Vector3f()
    private val tmpWorldToModel = Matrix4f()
    private val tmpRootDelta = RootDelta()
    private val tmpWarpDelta = RootDelta()
    private val warpTargets = query(WarpTarget::class)
    private val tmpMove = Vector3f()

    override fun invalidateCache() {
        super.invalidateCache()
        gates.clear()
        maskPoses.clear()
    }

    override fun update(dt: Float) {
        if (!scene.isRunning) {
            previewInEditMode(dt)
            return
        }
        visibility?.beginFrame()

        var updated = 0
        var skipped = 0
        animated.forEach { go ->
            val ago = AnimatedGameObject(
                go.getComponent<Animator>() ?: return@forEach,
                go.getComponent<SkeletonComponent>() ?: return@forEach,
            )
            val gate = gates.getOrPut(ago.skeleton) { AnimationUpdateGate() }
            val step = gate.consume(lodInterval(ago), dt)
            if (step <= 0f && dt > 0f) {
                skipped++
                return@forEach
            }
            updated++
            // Update animator state first (selects animation based on state)
            ago.animator.update(step)
            // Then update the animation
            updateAnimation(ago, step)
            if (drawIkDebug) drawIkDebug(ago)
        }
        EngineStats.animationsUpdated.set(updated)
        EngineStats.animationsSkipped.set(skipped)
    }

    /**
     * Edit mode: only Animators whose inspector Play is on move; no events reach gameplay. A character with IK preview
     * on ([IkSetup.preview]) holds its current pose and solves its IK on top every frame.
     */
    private fun previewInEditMode(dt: Float) {
        animated.forEach { go ->
            val animator = go.getComponent<Animator>() ?: return@forEach
            val ikPreview = go.getComponent<IkSetup>()?.preview == true
            if (!animator.editPreview && !ikPreview) return@forEach
            val skeleton = go.getComponent<SkeletonComponent>() ?: return@forEach
            val ago = AnimatedGameObject(animator, skeleton)
            if (animator.editPreview) updateAnimation(ago, dt, editMode = true) else solveIkOnHeldPose(ago)
            if (drawIkDebug && ikPreview) drawIkDebug(ago)
        }
    }

    private fun solveIkOnHeldPose(ago: AnimatedGameObject) {
        ago.animator.applyPose(ago.skeleton)
        applyIk(ago, sourceFresh = true)
        SkeletonMath.buildSkinMatrices(ago.skeleton.pose, ago.skeleton.matrixPalette)
        ago.skeleton.markPaletteDirty()
    }

    private fun lodInterval(ago: AnimatedGameObject): Float {
        val lod = ago.animator.lod
        if (!lod.enabled) return 0f
        val test = visibility ?: return 0f
        val skeleton = ago.skeleton
        val world = skeleton.gameObject?.getComponent<Transform>()?.worldMatrix ?: return 0f
        world.transformPosition(skeleton.boundsCenter, tmpCenter)
        world.getScale(tmpScale)
        val scale = maxOf(tmpScale.x, tmpScale.y, tmpScale.z)
        val visible = test.isVisible(tmpCenter, skeleton.boundsRadius * scale)
        val distance = test.viewerPosition(tmpViewer)?.distance(tmpCenter)
        return lod.intervalFor(visible, distance)
    }

    private fun drawIkDebug(ago: AnimatedGameObject) {
        val sink = ikDebugSink ?: return
        val pose = ago.skeleton.pose
        val world = ago.skeleton.gameObject?.getComponent<Transform>()?.worldMatrix
        IkDebugDraw.collect(ago.animator.ik, pose.skeleton, pose.localTransforms, world, sink)
    }

    private fun publishEvents(ago: AnimatedGameObject, machine: AnimationStateMachine) {
        val events = eventSystem ?: return
        if (machine.firedEvents.isEmpty()) return
        val owner = ago.skeleton.gameObject ?: return
        for (e in machine.firedEvents) events.publish(AnimationEvent(owner, e.name, e.state))
    }

    /**
     * GPL-29 §6B (ANI-54): while the character carries its mount ([MountRiderComponent.carried], gameplay's call), the
     * arm of the carry socket holds it at the side ([CarryArm]), fading in and out over [Animator.CARRY_FADE_SECONDS].
     */
    private fun applyCarry(ago: AnimatedGameObject, dt: Float) {
        val animator = ago.animator
        val rider = ago.skeleton.gameObject?.getComponent<MountRiderComponent>()
        val side = rider?.let { CarrySide.ofSocket(it.carrySocket) }
        val goal = if (rider?.carried == true && side != null) 1f else 0f
        val step = if (Animator.CARRY_FADE_SECONDS <= 0f) 1f else dt / Animator.CARRY_FADE_SECONDS
        animator.carryWeight = if (goal > animator.carryWeight) minOf(goal, animator.carryWeight + step) else maxOf(goal, animator.carryWeight - step)
        if (animator.carryWeight <= 0f) return
        animator.carrySide = side ?: animator.carrySide
        val pose = ago.skeleton.pose
        CarryArm.apply(pose.skeleton, pose.localTransforms, animator.carrySide, animator.carryWeight)
    }

    private fun applyIk(ago: AnimatedGameObject, sourceFresh: Boolean) {
        val rig = ago.animator.ik
        if (!rig.isActive && rig.basePose == null) return
        val worldMatrix = ago.skeleton.gameObject?.getComponent<Transform>()?.worldMatrix
        val worldToModel = worldMatrix?.let { tmpWorldToModel.set(it).invert() }
        val pose = ago.skeleton.pose
        IkPass.run(rig, pose.skeleton, pose.localTransforms, worldToModel, sourceFresh)
    }

    /** The controller pose limited to the animator's mask, over the base pose; [controller] itself when unmasked. */
    private fun masked(ago: AnimatedGameObject, controller: Pose, dt: Float): Pose {
        val skeleton = ago.skeleton.pose.skeleton
        val mask = ago.animator.boneMask(skeleton) ?: return controller
        val base = maskPoses.getOrPut(ago.skeleton) { Pose(controller.boneCount) to Pose(controller.boneCount) }
            .takeIf { it.first.boneCount == controller.boneCount }
            ?: (Pose(controller.boneCount) to Pose(controller.boneCount)).also { maskPoses[ago.skeleton] = it }
        ago.animator.evaluateBasePose(skeleton, dt, base.first)
        blendPosesMasked(base.first, controller, 1f, mask, base.second)
        return base.second
    }

    private fun updateAnimation(ago: AnimatedGameObject, dt: Float, editMode: Boolean = false) {
        val animator = ago.animator
        val pose = ago.skeleton.pose
        val skeleton = pose.skeleton

        // The inspector plays a clip over the controller: it wins until Stop/Reset, gameplay's writes wait.
        animator.inspectorClip?.let { clip ->
            if ((editMode || !animator.controllerPaused) && clip.duration > 0f) {
                animator.inspectorTime = (animator.inspectorTime + dt) % clip.duration
            }
            animator.applyPose(ago.skeleton)
            return
        }

        // Root motion (ANI-45): the root is pinned in place and its movement goes to the Animator for gameplay.
        val root = if (animator.rootMotion.enabled) animator.rootBone(skeleton)?.takeIf { it.index in pose.localTransforms.indices } else null

        val machine = animator.stateMachine
        if (machine != null) {
            machine.rootMotion = root?.let { it to animator.rootMotion }
            if (machine.pinRoot == null && machine.controller.states.any { it.pinRoot }) machine.pinRoot = animator.rootBone(skeleton)
            // Paused from the inspector while playing: the controller holds its pose.
            val advancing = editMode || !animator.controllerPaused
            if (advancing) machine.update(dt)
            if (!editMode) publishEvents(ago, machine)
            val result = masked(ago, machine.pose, dt)
            for (i in 0 until minOf(result.boneCount, pose.localTransforms.size)) {
                result.toMatrix(i, pose.localTransforms[i])
            }
            if (root != null) {
                RootMotion.pin(pose.localTransforms[root.index], root, animator.rootMotion)
                if (advancing && !editMode) {
                    animator.addRootMotion(warpedMachineMotion(ago, machine, root) ?: machine.rootDelta)
                    applyRootMotion(ago)
                }
            }
            // GPL-29: parameter-driven tilts (swimPitch) turn the pinned pose, before IK.
            machine.controller.tilts.takeIf { it.isNotEmpty() }?.let { tilts ->
                BoneTilts.apply(tilts, machine.parameters, skeleton, pose.localTransforms) { machine.stateWeight(it.states) }
            }
            if (!editMode) applyCarry(ago, dt)
            applyIk(ago, sourceFresh = true)
            SkeletonMath.buildSkinMatrices(pose, ago.skeleton.matrixPalette)
            ago.skeleton.markPaletteDirty()
            return
        }

        var sourceFresh = false

        if (animator.isPlaying || editMode) {
            val animation = animator.currentAnimation
            if (animation != null) {
                animator.currentTime += dt
                var blendAlpha = 1f

                if (animator.blendTime > 0f) {
                    // During blending: blend between previous and new animation
                    animator.blendTime -= dt
                    val alpha = 1f - (animator.blendTime / animator.blendDuration)

                    animator.previousAnimation?.let { prev ->
                        blendAlpha = alpha.coerceIn(0f, 1f)
                        // Update previous animation time
                        animator.previousTime += dt

                        // Apply previous animation to skeleton and snapshot
                        prev.update(animator.previousTime, skeleton)
                        val prevPose = skeleton.getAllBones().map { bone ->
                            if (bone.index < pose.localTransforms.size) Matrix4f(bone.localTransform)
                            else Matrix4f()
                        }

                        // Apply new animation to skeleton and snapshot
                        animation.update(animator.currentTime, skeleton)
                        val newPose = skeleton.getAllBones().map { bone ->
                            if (bone.index < pose.localTransforms.size) Matrix4f(bone.localTransform)
                            else Matrix4f()
                        }

                        // Blend between the two poses
                        skeleton.getAllBones().forEach { bone ->
                            if (bone.index in 0 until pose.localTransforms.size) {
                                val idx = bone.index
                                blendTransforms(bone.localTransform, prevPose[idx], newPose[idx], alpha)
                            }
                        }
                    } ?: animation.update(animator.currentTime, skeleton)
                } else {
                    animation.update(animator.currentTime, skeleton)
                }

                // Copy the skeleton's bone transforms to the pose's local transforms
                skeleton.getAllBones().forEach { bone ->
                    if (bone.index in 0 until pose.localTransforms.size) {
                        pose.localTransforms[bone.index].set(bone.localTransform)
                    }
                }
                if (root != null) {
                    RootMotion.pin(pose.localTransforms[root.index], root, animator.rootMotion)
                    if (!editMode) {
                        useSceneWarpTargets(ago)
                        val (position, yaw, scale) = objectPose(ago)
                        animator.gatherClipRootMotion(root, dt, blendAlpha, position, yaw, scale)
                        applyRootMotion(ago)
                    }
                }
                sourceFresh = true
            }
        }

        if (sourceFresh && !editMode) applyCarry(ago, dt)
        applyIk(ago, sourceFresh)

        // Apply global transforms and skin matrices (ALWAYS, even if not playing)
        SkeletonMath.computeGlobalTransforms(skeleton.rootBone, pose.localTransforms, pose.globalTransforms)
        SkeletonMath.buildSkinMatrices(pose, ago.skeleton.matrixPalette)
        ago.skeleton.markPaletteDirty()
    }

    /** The controller's leading state warped by the warp targets (ANI-47), or null when no warp acts this update. */
    private fun warpedMachineMotion(ago: AnimatedGameObject, machine: AnimationStateMachine, root: RootBone): RootDelta? {
        val span = machine.leadSpan ?: return null
        val windows = span.motion.warpWindows
        if (windows.isEmpty()) return null
        useSceneWarpTargets(ago)
        val animator = ago.animator
        val duration = span.motion.duration(machine.parameters)
        val (position, yaw, scale) = objectPose(ago)
        return animator.warpedRootMotion(span.motion, windows, duration, span.loop, span.from * duration, span.to * duration,
            { a, b, out -> span.motion.rootMotion(machine.parameters, a / duration, b / duration, span.loop, root, animator.rootMotion, out) },
            position, yaw, scale, tmpWarpDelta)
    }

    /**
     * Scene [WarpTarget]s (ANI-47): each one names a window, and optionally the character, whose root lands on it. Used
     * once per window and character; gameplay's own `setWarpTarget` calls are not limited.
     */
    private fun useSceneWarpTargets(ago: AnimatedGameObject) {
        val animator = ago.animator
        val owner = ago.skeleton.gameObject ?: return
        warpTargets.forEach { go ->
            val target = go.getComponent<WarpTarget>() ?: return@forEach
            if (target.window.isBlank() || target.window in animator.landedWarps || animator.warpTarget(target.window) != null) return@forEach
            if (target.character.isNotBlank() && target.character != owner.name) return@forEach
            val transform = go.getComponent<Transform>() ?: return@forEach
            animator.setWarpTarget(target.window, worldPosition(transform), Math.toRadians(transform.rotation.y.toDouble()).toFloat())
        }
    }

    /** World position, yaw (radians, `rotation.y`) and scale of the animated object. */
    private fun objectPose(ago: AnimatedGameObject): Triple<Vector3f, Float, Vector3f> {
        val transform = ago.skeleton.gameObject?.getComponent<Transform>() ?: return Triple(Vector3f(), 0f, Vector3f(1f))
        return Triple(worldPosition(transform), Math.toRadians(transform.rotation.y.toDouble()).toFloat(), Vector3f(transform.scale))
    }

    /**
     * Where [transform] is in the world. A top-level object's translation is read directly: the world matrix is only
     * rebuilt late in the frame (TransformSystem), so it lags on the first frame and after root motion moved the object.
     */
    private fun worldPosition(transform: Transform): Vector3f =
        if (transform.gameObject?.parent?.getComponent<Transform>() == null) Vector3f(transform.translation)
        else transform.worldMatrix.getTranslation(Vector3f())

    /**
     * [RootMotionSettings.applyToObject]: moves the object's [Transform] by the gathered root movement, turned into the
     * direction it faces (its yaw, `rotation.y`; the object is assumed upright) and scaled like it.
     */
    private fun applyRootMotion(ago: AnimatedGameObject) {
        if (!ago.animator.rootMotion.applyToObject) return
        val transform = ago.skeleton.gameObject?.getComponent<Transform>() ?: return
        val delta = ago.animator.consumeRootMotion(tmpRootDelta)
        if (delta.isZero) return
        val move = tmpMove.set(delta.translation).mul(transform.scale)
        move.rotateY(Math.toRadians(transform.rotation.y.toDouble()).toFloat())
        transform.translation.add(move)
        transform.rotation.y += Math.toDegrees(delta.yaw.toDouble()).toFloat()
    }

    /**
     * Blends between two transforms using linear interpolation for position/scale
     * and spherical linear interpolation for rotation.
     */
    private fun blendTransforms(
        out: Matrix4f,
        from: Matrix4f,
        to: Matrix4f,
        alpha: Float
    ) {
        val t1 = Vector3f()
        val r1 = Quaternionf()
        val s1 = Vector3f()
        from.getTranslation(t1)
        from.getUnnormalizedRotation(r1)
        from.getScale(s1)

        val t2 = Vector3f()
        val r2 = Quaternionf()
        val s2 = Vector3f()
        to.getTranslation(t2)
        to.getUnnormalizedRotation(r2)
        to.getScale(s2)

        t1.lerp(t2, alpha)
        r1.slerp(r2, alpha)
        s1.lerp(s2, alpha)

        out.translationRotateScale(t1, r1, s1)
    }

    data class AnimatedGameObject(val animator: Animator, val skeleton: SkeletonComponent)
}
