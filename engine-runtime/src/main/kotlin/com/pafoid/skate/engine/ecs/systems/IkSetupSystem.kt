package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.animation.hold.HandGrips
import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSetupBinder
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.ecs.EcsChanges
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Nesting
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.BoneAttachment
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.utils.SkeletonMath
import org.joml.Matrix4f
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.reflect.KClass

/**
 * Runs once every object is where this frame draws it, and solves the pose of [AnimationSystem] again for the targets
 * and goals of this frame: a hand on something that moves does not trail it. [AnimationSystem] itself solves with the
 * goals of the frame before, for the systems between the two. In edit mode only setups with [IkSetup.preview] on run.
 * A target name means the nearest object of that name ([findIkTarget]).
 *
 * Resolved targets are cached per setup and name: a cached target is kept while it still has that name and
 * still hangs in the same scope, checked by walking its parents. The scene is searched again only when the ECS
 * structure changed ([EcsChanges]), when the cached target was renamed or moved out, and for a name that found
 * nothing, at most every [MISS_RETRY_FRAMES] frames (a rename does not change the structure version). Renaming
 * another object to a name that is already resolved does not take the target over until the structure changes.
 */
class IkSetupSystem : System() {
    override val runsInEditMode: Boolean get() = true

    override val phase: SystemPhase get() = SystemPhase.LATE_UPDATE
    override val runsAfter: List<KClass<out System>> get() = listOf(TransformSystem::class)
    override val runsBefore: List<KClass<out System>> get() = listOf(CameraManager::class, FootIkSystem::class)

    private val worldToModel = Matrix4f()
    private val characters = query(
        IkSetup::class,
        Animator::class,
        SkeletonComponent::class,
        nesting = Nesting.OUTERMOST,
    )
    private val bindings = IdentityHashMap<IkSetup, Binding>()
    private var frame = 0L

    /** Scene searches for target names, for tests: a cached target costs none. */
    var targetSearchCount = 0
        private set

    private class Binding(val binder: IkSetupBinder, val animator: Animator) {
        val targets = HashMap<String, TargetRef>()
    }

    private class TargetRef(
        val target: GameObject?,
        val scope: GameObject?,
        val version: Long,
        val searchedFrame: Long,
    )

    override fun update(dt: Float) {
        frame++
        val running = scene.isRunning
        val seen = Collections.newSetFromMap(IdentityHashMap<IkSetup, Boolean>())
        characters.forEach { go ->
            val setup = go.getComponent<IkSetup>() ?: return@forEach
            if (!running && !setup.preview) return@forEach
            val animator = go.getComponent<Animator>() ?: return@forEach
            val skeleton = go.getComponent<SkeletonComponent>() ?: return@forEach
            seen += setup
            val binding = bindings.getOrPut(setup) { Binding(IkSetupBinder(), animator) }
            val moved = aim(go, setup, binding, skeleton.pose.skeleton, dt)
            if (moved && animator.posed && !keepsItsPose(go, animator)) solveAgain(go, animator, skeleton)
        }
        bindings.entries.removeIf { (setup, binding) ->
            (setup !in seen).also { gone -> if (gone) release(setup, binding.binder, binding.animator) }
        }
    }

    /** Gives the chains their goals of this frame; false when none of them acts on the pose, before or now. */
    private fun aim(go: GameObject, setup: IkSetup, binding: Binding, bones: Skeleton, dt: Float): Boolean {
        val binder = binding.binder
        val animator = binding.animator
        val wasActive = binder.isActive
        val firstPose = scene.isRunning && (animator.starting || !animator.started)
        val fade = if (firstPose) Float.POSITIVE_INFINITY else dt
        binder.update(setup, bones, animator.ik, fade, animator::ikWeight) { name ->
            worldMatrixOf(go, binding, name)
        }
        return wasActive || binder.isActive
    }

    private fun solveAgain(go: GameObject, animator: Animator, skeleton: SkeletonComponent) {
        val pose = skeleton.pose
        val rig = animator.ik
        worldToModel.set(go.worldMatrix()).invert()
        IkPass.run(rig, pose.skeleton, pose.localTransforms, worldToModel, sourceFresh = rig.basePose == null)
        HandGrips.apply(rig, pose.skeleton, pose.localTransforms)
        SkeletonMath.buildSkinMatrices(pose, skeleton.matrixPalette)
        skeleton.markPaletteDirty()
        go.children.forEach { child ->
            if (child.getComponent<BoneAttachment>()?.enabled == true && placeOnBone(child)) child.updateWorldMatrices()
        }
    }

    private fun release(setup: IkSetup, binder: IkSetupBinder, animator: Animator) {
        binder.detach(animator.ik)
        animator.ik.basePose = null
        if (!scene.isRunning) setup.gameObject?.getComponent<SkeletonComponent>()?.let(animator::applyPose)
    }

    private fun worldMatrixOf(character: GameObject, binding: Binding, name: String): Matrix4f? {
        val ref = binding.targets[name]
        val cached = ref != null && isCacheGood(ref, character, name)
        val target = if (cached) ref?.target else resolve(character, binding, name)
        return target?.getComponent<Transform>()?.worldMatrix
    }

    private fun isCacheGood(ref: TargetRef, character: GameObject, name: String): Boolean {
        val cached = ref.target
        return ref.version == EcsChanges.version && when (cached) {
            null -> frame - ref.searchedFrame < MISS_RETRY_FRAMES
            else -> isStillTarget(cached, name, character, ref.scope)
        }
    }

    private fun resolve(character: GameObject, binding: Binding, name: String): GameObject? {
        targetSearchCount++
        val match = findIkTarget(character, name)
        binding.targets[name] = TargetRef(match?.target, match?.scope, EcsChanges.version, frame)
        return match?.target
    }

    /** The cached [target] still answers [name] from under the [scope] where it was found. */
    private fun isStillTarget(target: GameObject, name: String, character: GameObject, scope: GameObject?): Boolean {
        var node: GameObject? = target.takeIf { it.name == name }
        while (node != null && node !== scope) {
            val otherCharacter = scope !== character && node.getComponent<IkSetup>() != null
            node = if (otherCharacter) null else node.parent
        }
        return node != null
    }

    companion object {
        /** A name that found nothing is searched again after this many frames, so a rename to it is picked up. */
        const val MISS_RETRY_FRAMES = 30L
    }
}
