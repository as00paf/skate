package com.pafoid.skate.editor.commands.render

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.attachComponent
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.removeComponent
import com.pafoid.skate.engine.render.post.PostProcessComponent
import com.pafoid.skate.engine.render.post.PostProcessOverrides

/**
 * Sets a scene's post-processing overrides (REN-45 §5.3). `null` means the scene has no [PostProcessComponent]: a
 * null [before] adds one (Add scene override), a null [after] removes it (Remove scene override). Undo restores the
 * previous state, re-attaching the same component instance.
 */
class SetScenePostProcessCommand(
    private val scene: Scene,
    private val before: PostProcessOverrides?,
    after: PostProcessOverrides?,
) : Command {
    private val after = after?.copy(values = after.values.clamped())
    private var component: PostProcessComponent? = current()

    val isNoOp: Boolean get() = before == after

    private fun current(): PostProcessComponent? = scene.components.firstOrNull { it is PostProcessComponent } as PostProcessComponent?

    private fun apply(state: PostProcessOverrides?) {
        // Execute, undo and redo all change what the scene file holds (EDT-120 review).
        scene.isDirty = true
        val existing = current()
        if (state == null) {
            if (existing != null) {
                component = existing
                scene.removeComponent(existing)
            }
            return
        }
        val target = existing ?: (component ?: PostProcessComponent()).also { c ->
            scene.attachComponent(c)
            if (c.uId < 0) c.generateId()
            c.init(scene)
            component = c
        }
        target.restore(state)
    }

    override fun execute() = apply(after)
    override fun undo() = apply(before)

    override fun getDisplayName(): String = "Set Scene Post-Processing"
    override fun getTargetName(): String = scene.name
}
