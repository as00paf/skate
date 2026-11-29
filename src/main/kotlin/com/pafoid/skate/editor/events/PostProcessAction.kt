package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.render.post.PostProcessOverrides
import com.pafoid.skate.engine.render.post.PostProcessProfile

/** Edits from the Post-Processing window and inspector (REN-45 §5.3); handled with undoable commands. */
sealed class PostProcessAction(eventName: String) : Event(eventName) {
    /** A finished edit of the project defaults: [before] is the profile from before the gesture started. */
    data class SetDefaults(
        val before: PostProcessProfile,
        val after: PostProcessProfile,
    ) : PostProcessAction("post_process.set_defaults")

    /** A finished edit of [scene]'s overrides; null = no override component (adds or removes it). */
    data class SetScene(
        val scene: Scene,
        val before: PostProcessOverrides?,
        val after: PostProcessOverrides?,
    ) : PostProcessAction("post_process.set_scene")
}
