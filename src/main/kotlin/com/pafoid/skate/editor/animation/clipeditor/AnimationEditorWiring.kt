package com.pafoid.skate.editor.animation.clipeditor

import com.pafoid.skate.editor.Editor
import com.pafoid.skate.editor.animation.mocap.AnimationClipCreated
import com.pafoid.skate.editor.animation.mocap.VideoToAnimationWiring
import com.pafoid.skate.editor.systems.UnsavedAsset
import com.pafoid.skate.editor.systems.UnsavedKind
import com.pafoid.skate.editor.ui.actions.AnimationClipControls
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.core.Engine
import java.io.File

object AnimationEditorWiring {
    const val WINDOW = "window.animation_editor"

    fun create(engine: Engine, editor: Editor): AnimationEditorController {
        val controller = AnimationEditorController(
            execute = { editor.undoRedoManager.executeCommand(it) },
            rigFor = { VideoToAnimationWiring.skeletonFor(engine, it) },
            loadAnimationFile = { file -> AnimationLoader().loadAnimations(file.absolutePath).first() },
        )
        fun openAndShow(path: String) {
            controller.open(File(path))
            EditorViews.windows.show(WINDOW)
        }
        // Unsaved clips are listed by the editor's close prompt.
        editor.unsavedAssets.register {
            controller.unsavedDocuments().map { doc ->
                UnsavedAsset(UnsavedKind.ANIMATION_CLIP, doc.file.path, doc.file.name, save = { controller.save(doc) }, discard = { controller.discard(doc) })
            }
        }
        EditorViews.animationClips = object : AnimationClipControls {
            override fun open(path: String) {
                runCatching { openAndShow(path) }
                    .onFailure { engine.logger.logError("Cannot open the clip $path", it, source = "editor") }
            }
        }
        // A clip made by Video to Animation opens here right away.
        engine.eventSystem.subscribe<AnimationClipCreated> { openAndShow(it.path) }
        return controller
    }
}
