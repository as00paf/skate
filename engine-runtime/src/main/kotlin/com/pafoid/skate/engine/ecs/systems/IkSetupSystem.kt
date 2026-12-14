package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.animation.ik.IkSetupBinder
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.getComponent
import org.joml.Matrix4f
import java.util.Collections
import java.util.IdentityHashMap

/**
 * Registered right before [AnimationSystem]: after gameplay and physics set goals, before the solve. In edit mode only
 * setups with [IkSetup.preview] on run. Target names are looked up in the character's own hierarchy first, then in
 * the scene outside other characters.
 */
class IkSetupSystem : System(priority = ExecutionPriority.DEFAULT) {
    private val characters = query(IkSetup::class, Animator::class, SkeletonComponent::class, topLevelOnly = true)
    private val binders = IdentityHashMap<IkSetup, Pair<IkSetupBinder, Animator>>()

    override fun update(dt: Float) {
        val running = scene.isRunning
        // By identity: IkSetup is a data class, and two characters can have equal setups.
        val seen = Collections.newSetFromMap(IdentityHashMap<IkSetup, Boolean>())
        characters.forEach { go ->
            val setup = go.getComponent<IkSetup>() ?: return@forEach
            if (!running && !setup.preview) return@forEach
            val animator = go.getComponent<Animator>() ?: return@forEach
            val skeleton = go.getComponent<SkeletonComponent>()?.pose?.skeleton ?: return@forEach
            seen += setup
            val binder = binders.getOrPut(setup) { IkSetupBinder() to animator }.first
            // Animation advances after this system, so the state and clip-curve weight is last frame's, like goals.
            binder.update(setup, skeleton, animator.ik, dt, animator::ikWeight) { name -> worldMatrixOf(go, name) }
        }
        binders.entries.removeIf { (setup, entry) ->
            (setup !in seen).also { gone -> if (gone) release(setup, entry.first, entry.second) }
        }
    }

    private fun release(setup: IkSetup, binder: IkSetupBinder, animator: Animator) {
        binder.detach(animator.ik)
        animator.ik.basePose = null
        if (!scene.isRunning) setup.gameObject?.getComponent<SkeletonComponent>()?.let(animator::applyPose)
    }

    private fun worldMatrixOf(character: GameObject, name: String): Matrix4f? {
        val target = findIn(character, name, skipCharacters = false) ?: findIn(scene, name, skipCharacters = true) ?: return null
        return target.getComponent<Transform>()?.worldMatrix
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
}
