package com.pafoid.skate.game.samples

import com.pafoid.skate.engine.physics3d.PhysicsBackend

/** The first check fails if Jolt fell back to Bullet. */
class FeatureShowcaseJoltSmokeTest : FeatureShowcaseSmokeTest() {
    override val backend: PhysicsBackend get() = PhysicsBackend.JOLT
}
