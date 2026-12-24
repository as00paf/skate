package com.pafoid.skate.testing

import com.pafoid.skate.engine.physics3d.Physics3DFactory
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtensionContext

class GlobalStateGuardTest {

    private val context = mockk<ExtensionContext> { every { displayName } returns "leaky()" }

    @AfterEach
    fun reset() {
        Physics3DFactory.defaultBackend = PhysicsBackend.BULLET
    }

    @Test
    fun GlobalStateGuard_LeakedBackend_FailsNamingTheTestAndRestoresBullet() {
        Physics3DFactory.defaultBackend = PhysicsBackend.SIMPLE

        val error = assertThrows<AssertionError> { GlobalStateGuard().afterEach(context) }

        assertTrue("leaky()" in error.message.orFail() && "SIMPLE" in error.message.orFail(), error.message)
        assertEquals(PhysicsBackend.BULLET, Physics3DFactory.defaultBackend)
    }

    @Test
    fun GlobalStateGuard_BulletBackend_Passes() {
        assertDoesNotThrow { GlobalStateGuard().afterEach(context) }
    }
}
