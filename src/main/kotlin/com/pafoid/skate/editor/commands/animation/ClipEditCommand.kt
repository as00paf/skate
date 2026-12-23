package com.pafoid.skate.editor.commands.animation

import com.pafoid.skate.editor.animation.clipeditor.ClipDocument
import com.pafoid.skate.editor.commands.KeyedCommand
import com.pafoid.skate.editor.commands.SetValueCommand
import com.pafoid.skate.engine.animation.edit.SkClip

class ClipEditCommand(document: ClipDocument, before: SkClip, after: SkClip, val action: String) :
    SetValueCommand<SkClip>(before, after, { document.file.name }, { document.replace(it) }), KeyedCommand {
    override fun getDisplayName(): String = action.replace('_', ' ').replaceFirstChar { it.uppercase() }
    override val displayNameKey: String get() = "command.ClipEditCommand.$action"
}
