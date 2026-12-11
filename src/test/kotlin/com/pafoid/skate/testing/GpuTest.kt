package com.pafoid.skate.testing

import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.condition.DisabledIfEnvironmentVariable

/**
 * A test that needs a real GPU context. GitHub-hosted runners have no GPU, so these are disabled where `CI=true`. The
 * `gpu` tag keeps them out of `test` (parallel forks): `testGpu` runs them serially in one fork.
 */
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
@Tag("gpu")
@DisabledIfEnvironmentVariable(
    named = "CI", matches = "true",
    disabledReason = "needs an OpenGL context; CI runners have no GPU (run locally, see GpuTest)",
)
annotation class GpuTest
