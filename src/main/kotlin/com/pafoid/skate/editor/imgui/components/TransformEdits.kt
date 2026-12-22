package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.TransformCommand
import com.pafoid.skate.editor.commands.objects.UiRectCommand
import com.pafoid.skate.editor.operations.EntityOps
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ui.UIElementComponent

object TransformEdits {
    fun record(entries: List<TransformCommand.Entry>) {
        if (EditorViews.run(EntityOps.transform, EntityOps.TransformEdit(entries = entries)) is OpResult.Ok) {
            EditorViews.session?.engine?.sceneManager?.currentScene?.isDirty = true
        }
    }

    fun uiRect(
        gameObject: GameObject,
        element: UIElementComponent,
        before: UiRectCommand.Rect,
        after: UiRectCommand.Rect,
    ) {
        val scene = EditorViews.session?.engine?.sceneManager?.currentScene ?: return
        val targets = EntityOps.Targets.of(scene, listOf(gameObject))
        val args = EntityOps.UiRect(targets, element = element, before = before, after = after)
        if (EditorViews.run(EntityOps.setUiRect, args) is OpResult.Ok) scene.isDirty = true
    }
}
