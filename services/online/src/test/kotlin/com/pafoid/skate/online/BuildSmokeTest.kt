package com.pafoid.skate.online

import kotlin.test.Test
import kotlin.test.assertEquals

/** Placeholder: proves the service build runs its tests until the service brings its own. */
class BuildSmokeTest {
    @Test
    fun ServiceBuild_Tests_RunOnJava17() {
        // The service's Docker image runs eclipse-temurin:17, so its tests run on the same major version
        assertEquals("17", System.getProperty("java.specification.version"))
    }
}
