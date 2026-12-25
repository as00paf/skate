package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.KeyedCommand
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.GameObjectRef
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.keepPlace
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UiEditing
import com.pafoid.skate.engine.ui.UiRectF

class ReparentGameObjectCommand(
    gameObject: GameObject,
    newParent: GameObject,
    scene: Scene,
    before: GameObject? = null,
    private val keepLocal: Boolean = false,
) : Command, KeyedCommand {
    private val oldParent: GameObject = gameObject.parent ?: scene
    private val oldIndex: Int = oldParent.children.indexOf(gameObject)
    private val sameParent = newParent === oldParent

    private val movedRef = GameObjectRef(gameObject)
    private val oldParentRef = GameObjectRef(oldParent)
    private val newParentRef = GameObjectRef(newParent)
    private val beforeRef = before?.let(::GameObjectRef)
    private var poses: List<Command>? = null

    override val displayNameKey: String
        get() = if (sameParent) "command.ReparentGameObjectCommand.reorder" else "command.ReparentGameObjectCommand"

    override fun execute() {
        val moved = movedRef.get()
        val rect = if (poses == null && !keepLocal && !sameParent) uiRect(moved) else null
        val parent = newParentRef.get()
        val siblings = parent.children.filter { it !== moved }
        parent.addChild(moved, beforeRef?.let { siblings.indexOf(it.get()) } ?: -1)

        val steps = poses ?: posesFor(moved, parent, rect).also { poses = it }
        steps.forEach { it.execute() }
    }

    override fun undo() {
        poses.orEmpty().asReversed().forEach { it.undo() }
        oldParentRef.get().addChild(movedRef.get(), oldIndex)
    }

    private fun posesFor(moved: GameObject, parent: GameObject, rect: UiRectF?): List<Command> {
        if (keepLocal || sameParent) return emptyList()
        return listOfNotNull(transformsFor(moved, parent), rect?.let { rectFor(moved, parent, it) })
    }

    private fun transformsFor(moved: GameObject, parent: GameObject): Command? {
        val from = oldParentRef.get().worldMatrix()
        val to = parent.worldMatrix()
        val entries = firstTransforms(moved).mapNotNull { (gameObject, transform) ->
            val kept = TransformCommand.snapshot(transform)
            if (!kept.keepPlace(from, to) || kept == transform) return@mapNotNull null
            TransformCommand.Entry(gameObject, transform, kept)
        }
        return if (entries.isEmpty()) null else TransformCommand(entries)
    }

    private fun firstTransforms(gameObject: GameObject): List<Pair<GameObject, Transform>> {
        val own = gameObject.getComponent<Transform>()
        return if (own != null) listOf(gameObject to own) else gameObject.children.flatMap(::firstTransforms)
    }

    private fun uiRect(moved: GameObject): UiRectF? =
        if (moved.getComponent<UICanvasComponent>() != null) null else UiEditing.currentRect(moved)

    private fun rectFor(moved: GameObject, parent: GameObject, rect: UiRectF): Command? {
        val element = moved.getComponent<UIElementComponent>()
        val inside = UiEditing.currentRect(parent)
        if (element == null || inside == null || UiEditing.isLayoutManaged(moved)) return null
        val old = UiRectCommand.Rect.of(element)
        UiEditing.setRect(element, inside, rect)
        return UiRectCommand(moved, element, old, UiRectCommand.Rect.of(element))
    }

    override fun getDisplayName(): String = "${if (sameParent) "Reorder" else "Reparent"} ${movedRef.get().name}"
    override fun getTargetName(): String? = movedRef.get().name

    companion object {
        fun isValid(gameObject: GameObject, newParent: GameObject): Boolean =
            newParent !== gameObject.parent && fits(gameObject, newParent)

        fun fits(gameObject: GameObject, parent: GameObject): Boolean =
            parent !== gameObject && gameObject !in parent.ancestors()
    }
}
