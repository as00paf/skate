package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.animation.ik.IkSetupBinder
import com.pafoid.skate.engine.ecs.EcsChanges
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Nesting
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import org.joml.Matrix4f
import java.util.Collections
import java.util.IdentityHashMap

/**
 * Registered right before [AnimationSystem]: after gameplay and physics set goals, before the solve. In edit mode only
 * setups with [IkSetup.preview] on run. A target name means the nearest object of that name ([findIkTarget]).
 *
 * Resolved targets are cached per setup and name: a cached target is kept while it still has that name and
 * still hangs in the same scope, checked by walking its parents. The scene is searched again only when the ECS
 * structure changed ([EcsChanges]), when the cached target was renamed or moved out, and for a name that found
 * nothing, at most every [MISS_RETRY_FRAMES] frames (a rename does not change the structure version). Renaming
 * another object to a name that is already resolved does not take the target over until the structure changes.
 */
class IkSetupSystem : System() {
    override val runsInEditMode: Boolean get() = true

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
            val skeleton = go.getComponent<SkeletonComponent>()?.pose?.skeleton ?: return@forEach
            seen += setup
            val binding = bindings.getOrPut(setup) { Binding(IkSetupBinder(), animator) }
            val fade = if (running && !animator.started) Float.POSITIVE_INFINITY else dt
            binding.binder.update(setup, skeleton, animator.ik, fade, animator::ikWeight) { name ->
                worldMatrixOf(go, binding, name)
            }
        }
        bindings.entries.removeIf { (setup, binding) ->
            (setup !in seen).also { gone -> if (gone) release(setup, binding.binder, binding.animator) }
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
        return target?.getComponent<Transform>()?.let { seenFromTheBody(character, it.worldMatrix) }
    }

    /**
     * Physics has moved the character since the world matrices were last updated, and maybe not yet what it stands
     * on or holds: the target stays where both were last drawn together.
     */
    private fun seenFromTheBody(character: GameObject, target: Matrix4f): Matrix4f {
        val drawn = character.getComponent<Transform>()?.worldMatrix ?: return target
        return character.worldMatrix().mul(Matrix4f(drawn).invert()).mul(target)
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
