package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.animation.AnimationUpdateGate
import com.pafoid.skate.engine.animation.AnimationVisibility
import com.pafoid.skate.engine.animation.RootBone
import com.pafoid.skate.engine.animation.RootDelta
import com.pafoid.skate.engine.animation.RootMotion
import com.pafoid.skate.engine.animation.graph.AnimationStateMachine
import com.pafoid.skate.engine.animation.graph.BoneTilts
import com.pafoid.skate.engine.animation.graph.Pose
import com.pafoid.skate.engine.animation.graph.blendPosesMasked
import com.pafoid.skate.engine.animation.hold.HandGrips
import com.pafoid.skate.engine.animation.ik.CarryArm
import com.pafoid.skate.engine.animation.ik.CarrySide
import com.pafoid.skate.engine.animation.ik.IkDebugDraw
import com.pafoid.skate.engine.animation.ik.IkDebugSink
import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Nesting
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RagdollState
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WarpTarget
import com.pafoid.skate.engine.events.AnimationEvent
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.utils.SkeletonMath
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.IdentityHashMap

@Suppress("TooManyFunctions")
class AnimationSystem(
    /** Null: everything updates every frame. */
    var visibility: AnimationVisibility? = null,
    var eventSystem: EventSystem? = null,
) : System(), FrameListener {
    override val runsInEditMode: Boolean get() = true

    /** Paused in replay mode: the recorded pose drives the skin (animation.replay.PoseTrack). */
    override val runsInReplay: Boolean get() = false

    /** The engine's own flag: `Scene.isRunning` is still false in the first frame of a restarted scene. */
    var playing: () -> Boolean = { scene.isRunning }

    /** World space; wired to the renderer's debug drawer by the engine. */
    var ikDebugSink: IkDebugSink? = null
    var drawIkDebug: Boolean = false

    private val animated = query(Animator::class, SkeletonComponent::class, nesting = Nesting.OUTERMOST)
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
    private val tmpYaw = Quaternionf()

    override fun invalidateCache() {
        super.invalidateCache()
        gates.clear()
        maskPoses.clear()
    }

    override fun beginFrame() = poseNewcomers()

    override fun endFrame() = poseNewcomers()

    /**
     * A character is drawn before its first update when the game is held for loading, or when it spawned after this
     * system ran: it shows the start of its first clip instead of the bind pose.
     */
    private fun poseNewcomers() {
        if (!playing()) return
        animated.forEach { go ->
            val animator = go.getComponent<Animator>()?.takeUnless { it.started } ?: return@forEach
            val skeleton = go.getComponent<SkeletonComponent>() ?: return@forEach
            val ragdoll = go.getComponent<RagdollComponent>()?.state ?: RagdollState.ANIMATED
            if (ragdoll == RagdollState.ANIMATED) showFirstPose(AnimatedGameObject(animator, skeleton))
        }
    }

    private fun showFirstPose(ago: AnimatedGameObject) {
        val animator = ago.animator
        val pose = ago.skeleton.pose
        val machine = animator.stateMachine
        val root = movedRoot(ago)
        if (machine != null) {
            writeMachinePose(ago, machine, root, 0f)
        } else {
            if (!animator.isPlaying || animator.currentAnimation == null) return
            animator.applyPose(ago.skeleton)
            root?.let { RootMotion.pin(pose.localTransforms[it.index], it, animator.rootMotion) }
        }
        SkeletonMath.buildSkinMatrices(pose, ago.skeleton.matrixPalette)
        ago.skeleton.markPaletteDirty()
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
            ago.animator.beginUpdate()
            val step = gate.consume(if (ago.animator.starting) 0f else lodInterval(ago), dt)
            if (step <= 0f && dt > 0f) {
                skipped++
                return@forEach
            }
            updated++
            updateAnimation(ago, step)
            if (drawIkDebug) drawIkDebug(ago)
        }
        EngineStats.animationsUpdated.set(updated)
        EngineStats.animationsSkipped.set(skipped)
    }

    /** No events reach gameplay. A character with IK preview on holds its pose and solves its IK on top every frame. */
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

    private fun applyHolds(ago: AnimatedGameObject, dt: Float) {
        applyCarry(ago, dt)
        val pose = ago.skeleton.pose
        ago.animator.weaponHold?.apply(pose.skeleton, pose.localTransforms)
    }

    private fun applyCarry(ago: AnimatedGameObject, dt: Float) {
        val animator = ago.animator
        val rider = ago.skeleton.gameObject?.getComponent<MountRiderComponent>()
        val side = rider?.let { CarrySide.ofSocket(it.carrySocket) }
        val goal = if (rider?.carried == true && side != null) 1f else 0f
        val step = if (animator.starting || Animator.CARRY_FADE_SECONDS <= 0f) 1f else dt / Animator.CARRY_FADE_SECONDS
        animator.carryWeight = if (goal > animator.carryWeight) minOf(goal, animator.carryWeight + step) else maxOf(goal, animator.carryWeight - step)
        if (animator.carryWeight <= 0f) return
        animator.carrySide = side ?: animator.carrySide
        val pose = ago.skeleton.pose
        CarryArm.apply(pose.skeleton, pose.localTransforms, animator.carrySide, animator.carryWeight)
    }

    private fun applyIk(ago: AnimatedGameObject, sourceFresh: Boolean) {
        val rig = ago.animator.ik
        if (!rig.isActive && rig.basePose == null) return
        val worldToModel = ago.skeleton.gameObject?.let { tmpWorldToModel.set(it.worldMatrix()).invert() }
        val pose = ago.skeleton.pose
        IkPass.run(rig, pose.skeleton, pose.localTransforms, worldToModel, sourceFresh)
        HandGrips.apply(rig, pose.skeleton, pose.localTransforms)
    }

    /** [controller] itself when unmasked. */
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

    /** The bone whose movement moves the object instead of the pose. */
    private fun movedRoot(ago: AnimatedGameObject): RootBone? {
        val animator = ago.animator
        if (!animator.rootMotion.enabled) return null
        val pose = ago.skeleton.pose
        return animator.rootBone(pose.skeleton)?.takeIf { it.index in pose.localTransforms.indices }
    }

    private fun writeMachinePose(ago: AnimatedGameObject, machine: AnimationStateMachine, root: RootBone?, dt: Float) {
        val pose = ago.skeleton.pose
        val result = masked(ago, machine.pose, dt)
        for (i in 0 until minOf(result.boneCount, pose.localTransforms.size)) {
            result.toMatrix(i, pose.localTransforms[i])
        }
        if (root != null) RootMotion.pin(pose.localTransforms[root.index], root, ago.animator.rootMotion)
    }

    private fun updateAnimation(ago: AnimatedGameObject, dt: Float, editMode: Boolean = false) {
        val animator = ago.animator
        val pose = ago.skeleton.pose
        val skeleton = pose.skeleton

        animator.inspectorClip?.let { clip ->
            if ((editMode || !animator.controllerPaused) && clip.duration > 0f) {
                animator.inspectorTime = (animator.inspectorTime + dt) % clip.duration
            }
            animator.applyPose(ago.skeleton)
            return
        }

        val root = movedRoot(ago)
        animator.gameObject?.let { animator.placePose(it.worldMatrix()) }

        val machine = animator.stateMachine
        if (machine != null) {
            machine.rootMotion = root?.let { it to animator.rootMotion }
            val pinned = machine.bodyMoves.isNotEmpty() || machine.controller.states.any { it.pinRoot }
            if (machine.pinRoot == null && pinned) machine.pinRoot = animator.rootBone(skeleton)
            val advancing = editMode || !animator.controllerPaused
            if (advancing) {
                if (!editMode && !machine.isStarted) machine.start()
                machine.update(dt)
            }
            if (!editMode) publishEvents(ago, machine)
            writeMachinePose(ago, machine, root, dt)
            if (root != null && advancing && !editMode) {
                animator.addRootMotion(warpedMachineMotion(ago, machine, root) ?: machine.rootDelta)
                applyRootMotion(ago)
            }
            machine.controller.tilts.takeIf { it.isNotEmpty() }?.let { tilts ->
                BoneTilts.apply(tilts, machine.parameters, skeleton, pose.localTransforms) { machine.stateWeight(it.states) }
            }
            if (!editMode) applyHolds(ago, dt)
            applyIk(ago, sourceFresh = true)
            SkeletonMath.buildSkinMatrices(pose, ago.skeleton.matrixPalette)
            ago.skeleton.markPaletteDirty()
            return
        }

        var sourceFresh = false

        if (animator.isPlaying || editMode) {
            val animation = animator.currentAnimation
            if (animation != null) {
                animator.advanceClips(dt)
                var blendAlpha = 1f

                if (animator.blendTime > 0f) {
                    animator.blendTime -= dt
                    val alpha = 1f - (animator.blendTime / animator.blendDuration)

                    animator.previousAnimation?.let {
                        blendAlpha = alpha.coerceIn(0f, 1f)
                        animator.posePrevious(skeleton)
                        val prevPose = skeleton.getAllBones().map { bone ->
                            if (bone.index < pose.localTransforms.size) Matrix4f(bone.localTransform)
                            else Matrix4f()
                        }

                        animator.poseCurrent(skeleton)
                        val newPose = skeleton.getAllBones().map { bone ->
                            if (bone.index < pose.localTransforms.size) Matrix4f(bone.localTransform)
                            else Matrix4f()
                        }

                        skeleton.getAllBones().forEach { bone ->
                            if (bone.index in 0 until pose.localTransforms.size) {
                                val idx = bone.index
                                blendTransforms(bone.localTransform, prevPose[idx], newPose[idx], alpha)
                            }
                        }
                    } ?: animator.poseCurrent(skeleton)
                } else {
                    animator.poseCurrent(skeleton)
                }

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

        if (sourceFresh && !editMode) applyHolds(ago, dt)
        applyIk(ago, sourceFresh)

        SkeletonMath.buildSkinMatrices(pose, ago.skeleton.matrixPalette)
        ago.skeleton.markPaletteDirty()
    }

    /** Null when no warp acts this update. */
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

    /** Used once per window and character; gameplay's own `setWarpTarget` calls are not limited. */
    private fun useSceneWarpTargets(ago: AnimatedGameObject) {
        val animator = ago.animator
        val owner = ago.skeleton.gameObject ?: return
        warpTargets.forEach { go ->
            val target = go.getComponent<WarpTarget>() ?: return@forEach
            if (target.window.isBlank() || target.window in animator.landedWarps || animator.warpTarget(target.window) != null) return@forEach
            if (target.character.isNotBlank() && target.character != owner.name) return@forEach
            val transform = go.getComponent<Transform>() ?: return@forEach
            animator.setWarpTarget(target.window, go.worldPosition, worldYaw(go, transform))
        }
    }

    /** Yaw is radians, about world +Y. */
    private fun objectPose(ago: AnimatedGameObject): Triple<Vector3f, Float, Vector3f> {
        val owner = ago.skeleton.gameObject
        val transform = owner?.getComponent<Transform>()
        return if (owner == null || transform == null) {
            Triple(Vector3f(), 0f, Vector3f(1f))
        } else {
            Triple(owner.worldPosition, worldYaw(owner, transform), Vector3f(transform.scale))
        }
    }

    private fun worldYaw(go: GameObject, transform: Transform): Float =
        if (go.isTopLevel) {
            MotionMath.yawOfRotation(transform.orientation)
        } else {
            MotionMath.yawOfRotation(go.worldRotation)
        }

    /** The object is assumed upright: only its yaw turns the movement. */
    private fun applyRootMotion(ago: AnimatedGameObject) {
        if (!ago.animator.rootMotion.applyToObject) return
        val transform = ago.skeleton.gameObject?.getComponent<Transform>() ?: return
        val delta = ago.animator.consumeRootMotion(tmpRootDelta)
        if (delta.isZero) return
        val owner = ago.skeleton.gameObject ?: return
        val yaw = worldYaw(owner, transform)
        val move = tmpMove.set(delta.translation).mul(transform.scale).rotateY(yaw)
        if (owner.isTopLevel) {
            transform.translation.add(move)
            transform.rotateWorld(tmpYaw.rotationY(delta.yaw))
        } else {
            owner.setWorldPose(owner.worldPosition.add(move), Quaternionf().rotateY(yaw + delta.yaw))
        }
    }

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
