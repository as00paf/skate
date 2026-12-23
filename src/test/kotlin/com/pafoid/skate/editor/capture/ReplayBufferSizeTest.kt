package com.pafoid.skate.editor.capture

import com.pafoid.skate.editor.operations.ReplayRange
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ReplayBufferSizeTest {
    private val range = ReplayRange(1.0, 5.0)

    @Test
    fun First_HoldsTheRangeAndAMargin() = assertEquals(5f, ReplayBufferSize.first(range))

    @Test
    fun Next_GrowsByTheShortfall_WithHeadroom_UpToTheLimit() {
        val larger = requireNotNull(ReplayBufferSize.next(5f, held = 0.5, range))
        assertEquals(62.5f, larger, 1e-3f)
        assertTrue(requireNotNull(ReplayBufferSize.next(5f, held = 5.0, range)) > 5f, "it always grows")
        assertEquals(ReplayBufferSize.MAX_SECONDS, ReplayBufferSize.next(500f, held = 0.5, range))
        assertNull(ReplayBufferSize.next(ReplayBufferSize.MAX_SECONDS, held = 0.5, range), "then it is exported as is")
    }
}
