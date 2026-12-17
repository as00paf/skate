package com.pafoid.skate.engine.render.rhi.glcommon

import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test

class GlProgramTrackerTest {
    private val api = mockk<GlApi>(relaxed = true)
    private val programs = GlProgramTracker(api)

    @Test
    fun Use_BindsAProgramOnlyWhenItIsNotCurrent() {
        programs.use(3)
        programs.use(3)
        verify(exactly = 1) { api.useProgram(3) }
    }

    @Test
    fun Invalidate_BindsAgainAfterOutsideCodeMayHaveChangedIt() {
        programs.use(3)
        programs.invalidate()
        programs.use(3)
        verify(exactly = 2) { api.useProgram(3) }
    }

    @Test
    fun Forget_OnlyTheCurrentProgramIsBoundAgain() {
        programs.use(3)
        programs.forget(4)
        programs.use(3)
        verify(exactly = 1) { api.useProgram(3) }
        programs.forget(3)
        programs.use(3)
        verify(exactly = 2) { api.useProgram(3) }
    }
}
