package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.physics3d.PhysicsBackend

class FeatureShowcaseJoltSmokeTest : FeatureShowcaseSmokeTest() {
    override val backend: PhysicsBackend get() = PhysicsBackend.JOLT
}
