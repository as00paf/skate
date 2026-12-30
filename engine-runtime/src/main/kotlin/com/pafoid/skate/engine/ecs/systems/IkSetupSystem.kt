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
 * setups with [IkSetup.preview] on run. Target names are looked up in the character's own hierarchy first, then in
 * the scene outside other characters.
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
        val inCharacter: Boolean,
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
            else -> isStillTarget(cached, name, if (ref.inCharacter) character else null)
        }
    }

    private fun resolve(character: GameObject, binding: Binding, name: String): GameObject? {
        targetSearchCount++
        val own = findIn(character, name, skipCharacters = false)
        val target = own ?: findIn(scene, name, skipCharacters = true)
        binding.targets[name] = TargetRef(target, own != null, EcsChanges.version, frame)
        return target
    }

    /**
     * The cached [target] still answers [name] from where it was found: under [character] when given, otherwise in
     * the scene outside characters.
     */
    private fun isStillTarget(target: GameObject, name: String, character: GameObject?): Boolean {
        val scope = character ?: scene
        var node: GameObject? = target.takeIf { it.name == name }
        while (node != null && node !== scope) {
            if (character == null && node.getComponent<IkSetup>() != null) node = null else node = node.parent
        }
        return node === scope
    }

    /** With [skipCharacters], characters with their own [IkSetup] are skipped: two skaters never share a "front foot". */
    private fun findIn(root: GameObject, name: String, skipCharacters: Boolean): GameObject? {
        for (child in root.children) {
            if (skipCharacters && child.getComponent<IkSetup>() != null) continue
            if (child.name == name) return child
            findIn(child, name, skipCharacters)?.let { return it }
        }
        return null
    }

    companion object {
        /** A name that found nothing is searched again after this many frames, so a rename to it is picked up. */
        const val MISS_RETRY_FRAMES = 30L
    }
}
