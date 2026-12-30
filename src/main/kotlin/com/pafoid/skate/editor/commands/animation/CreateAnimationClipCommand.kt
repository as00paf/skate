package com.pafoid.skate.editor.commands.animation

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.operations.OpKind
import com.pafoid.skate.engine.animation.edit.SKANIM_EXTENSION
import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.animation.edit.SkClip
import java.io.File

class CreateAnimationClipCommand(private val clip: SkClip, val file: File) : Command {
    override val opKind: OpKind get() = OpKind.FILE

    override fun execute() {
        file.parentFile?.mkdirs()
        file.writeText(SkAnimFormat.encode(clip))
    }

    override fun undo() {}
    override fun getTargetName(): String = file.name

    companion object {
        fun freeFile(dir: File, base: String): File {
            val clean = base.replace(Regex("""[\\/:*?"<>|]+"""), "_").trim().ifEmpty { "Clip" }
            var file = File(dir, "$clean.$SKANIM_EXTENSION")
            var n = 2
            while (file.exists()) file = File(dir, "$clean ${n++}.$SKANIM_EXTENSION")
            return file
        }
    }
}
