package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.engine.animation.AnimationLodSettings
import com.pafoid.skate.engine.ecs.components.Animator
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SetAnimatorLodCommandTest {
    @Test
    fun Command_SetsSanitizedSettings_UndoRestores() {
        val animator = Animator()
        val command = SetAnimatorLodCommand(animator, AnimationLodSettings(nearDistance = 12f, farDistance = 6f, farRate = -1f))
        assertFalse(command.isNoOp)
        command.execute()
        assertEquals(AnimationLodSettings(nearDistance = 12f, farDistance = 12f, farRate = 0f), animator.lod)
        command.undo()
        assertEquals(AnimationLodSettings(), animator.lod)
    }

    @Test
    fun Command_SameSettingsIsNoOp() {
        assertTrue(SetAnimatorLodCommand(Animator(), AnimationLodSettings()).isNoOp)
    }
}
