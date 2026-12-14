package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.events.PostProcessAction
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.LookOps
import com.pafoid.skate.editor.operations.runFromEditor
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.render.post.PostProcessConfig

class PostProcessActionHandler(
    eventSystem: EventSystem,
    private val session: EditorSession,
    private val config: PostProcessConfig = PostProcessConfig.shared,
) {
    init {
        eventSystem.subscribe<PostProcessAction.SetDefaults> { event ->
            LookOps.setPostProcessDefaults.runFromEditor(session, LookOps.Defaults(event.after, event.before, config))
        }
        eventSystem.subscribe<PostProcessAction.SetScene> { event ->
            LookOps.setScenePostProcess.runFromEditor(session, LookOps.SceneOverrides(event.after, scene = event.scene, before = event.before, hasBefore = true))
        }
    }
}
