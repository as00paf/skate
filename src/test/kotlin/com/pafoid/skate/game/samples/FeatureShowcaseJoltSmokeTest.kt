package com.pafoid.skate.game.samples

import com.pafoid.skate.engine.physics3d.PhysicsBackend

/**
 * PHY-17 (Done when: the showcase runs on Jolt): the whole Feature Showcase smoke test, with the project created on
 * the Jolt backend. Every showcase check runs on a Jolt world, and the first one fails if Jolt fell back to Bullet.
 */
class FeatureShowcaseJoltSmokeTest : FeatureShowcaseSmokeTest() {
    override val backend: PhysicsBackend get() = PhysicsBackend.JOLT
}
