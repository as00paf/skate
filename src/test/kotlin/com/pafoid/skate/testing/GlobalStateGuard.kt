package com.pafoid.skate.testing

import com.pafoid.skate.engine.physics3d.Physics3DFactory
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import org.junit.jupiter.api.extension.AfterEachCallback
import org.junit.jupiter.api.extension.ExtensionContext

/**
 * Registered for every test (META-INF/services + `junit-platform.properties`). Fails a test that leaves
 * [Physics3DFactory.defaultBackend] off Bullet, then restores it. Opening a project and the export dialog's backend
 * setting write it, and under parallel forks a leaked SIMPLE or JOLT backend broke later physics tests in the same
 * fork (round 44: PhysicsDebugDrawTest after ProjectManagerCreateTest).
 */
class GlobalStateGuard : AfterEachCallback {

    override fun afterEach(context: ExtensionContext) {
        val leaked = Physics3DFactory.defaultBackend
        if (leaked == PhysicsBackend.BULLET) return
        Physics3DFactory.defaultBackend = PhysicsBackend.BULLET
        throw AssertionError(
            "${context.displayName} left Physics3DFactory.defaultBackend = $leaked: restore it (to BULLET) in @AfterEach or finally",
        )
    }
}
