package com.pafoid.skate.editor.commands.scene

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f

/**
 * Copies [original] next to it: moved by [offset] and turned by [rotationStep] (Euler degrees, added), both in its
 * parent's space. The repeat of a moved copy (Ctrl+D again) passes the move as the step.
 */
class DuplicateGameObjectCommand(
    private val original: GameObject,
    scene: Scene,
    gameObjectManager: GameObjectManager,
    private val offset: Vector3f = DEFAULT_OFFSET,
    private val rotationStep: Vector3f = Vector3f(),
) : AddBuiltObjectCommand(scene, gameObjectManager) {
    override fun build(): GameObject {
        val gameObject = original
        val duplicated = GameObject("${gameObject.name} (Copy)")
        val originalTransform = gameObject.getComponent<Transform>()
        val newTransform = Transform()
        originalTransform?.let { orig ->
            newTransform.copyFrom(orig)
        }
        newTransform.translation.add(offset)
        newTransform.rotation.add(rotationStep)
        duplicated.addComponent(newTransform)

        val originalRender = gameObject.getComponent<RenderComponent>()
        if (originalRender != null) {
            // A fresh id for the copy; the original keeps its own (it used to be the one renumbered).
            val newRender = originalRender.copy().also { it.uId = -1 }
            duplicated.addComponent(newRender)
        }

        return duplicated
    }

    override fun parent(): GameObject = original.parent ?: scene

    override fun getDisplayName(): String = "Duplicate ${original.name}"
    override fun getTargetName(): String = "${original.name} (Copy)"

    companion object {
        /** Where a plain duplicate goes: 1 m along X, so it does not hide the original. */
        val DEFAULT_OFFSET: Vector3f get() = Vector3f(1f, 0f, 0f)
    }
}
