package com.pafoid.skate.editor.commands.animation

import com.pafoid.skate.editor.animation.clipeditor.ClipDocument
import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.KeyedCommand
import com.pafoid.skate.engine.animation.edit.SkClip

/**
 * One edit of a clip in the animation editor: moving, scaling, keying, deleting or pasting keys, events and clip
 * properties.
 */
class ClipEditCommand(
    private val document: ClipDocument,
    private val before: SkClip,
    private val after: SkClip,
    val action: String,
) : Command, KeyedCommand {
    override fun execute() = document.replace(after)
    override fun undo() = document.replace(before)
    override fun getDisplayName(): String = action.replace('_', ' ').replaceFirstChar { it.uppercase() }
    override fun getTargetName(): String = document.file.name
    override val displayNameKey: String get() = "command.ClipEditCommand.$action"
}
