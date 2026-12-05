package com.pafoid.skate.editor.commands.scene

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UiFactory
import com.pafoid.skate.engine.ui.UiKind

/**
 * Creates a UI canvas or element. Elements go under [preferredParent] when it is part of a UI tree, otherwise under
 * the scene's first canvas, which is created on demand. A map marker goes under the map [preferredParent] is in,
 * otherwise the scene's first map, which is created on demand (GUI-21).
 */
class CreateUiCommand(
    private val kind: UiKind,
    private val scene: Scene,
    private val preferredParent: GameObject?,
) : Command {
    /** Every object this command added, with its parent, in the order added; redo replays them, undo reverts them. */
    private val attached = ArrayList<Pair<GameObject, GameObject>>()
    private var created: GameObject? = null
    private var previousSelection: GameObject? = null

    override fun execute() {
        previousSelection = scene.selectedGameObject
        if (attached.isEmpty()) {
            val obj = new(kind)
            attach(when (kind) {
                UiKind.CANVAS -> scene
                UiKind.MAP_MARKER -> resolveMap()
                else -> resolveParent()
            }, obj)
            created = obj
        } else {
            attached.forEach { (parent, child) -> parent.addChild(child) }
        }
        scene.selectedGameObject = created
        scene.isDirty = true
    }

    private fun new(kind: UiKind) = UiFactory.create(kind).also { it.addComponent(Transform()) }

    private fun attach(parent: GameObject, child: GameObject) {
        parent.addChild(child)
        attached += parent to child
    }

    private fun resolveParent(): GameObject {
        preferredParent?.takeIf { UiFactory.isUi(it) }?.let { return it }
        find(scene) { it.getComponent<UICanvasComponent>() != null }?.let { return it }
        return new(UiKind.CANVAS).also { attach(scene, it) }
    }

    private fun resolveMap(): GameObject {
        generateSequence(preferredParent) { it.parent }.firstOrNull { UiFactory.isMap(it) }?.let { return it }
        find(scene) { UiFactory.isMap(it) }?.let { return it }
        val parent = resolveParent()
        return new(UiKind.MAP).also { attach(parent, it) }
    }

    private fun find(node: GameObject, match: (GameObject) -> Boolean): GameObject? {
        if (match(node)) return node
        node.children.forEach { child -> find(child, match)?.let { return it } }
        return null
    }

    override fun undo() {
        if (created == null) return
        attached.asReversed().forEach { (parent, child) -> parent.removeChild(child) }
        scene.selectedGameObject = previousSelection
        scene.isDirty = true
    }

    override fun getDisplayName(): String = "Create UI ${kind.name.lowercase().replace('_', ' ')}"
    override fun getTargetName(): String? = created?.name
}
