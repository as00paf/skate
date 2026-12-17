// :guards: the architecture guards that only read source files. No project dependencies: a guard-only
// job compiles these few thousand lines, not the engine and the editor. The guards that load engine or editor classes
// stay in the root project's src/test/.../architecture.
// testFixtures: the source helpers (SourceModules, MainSources, TestSources, SourceIndex, KotlinSourceScan) the guards
// share with root's class-loading guards and the engine and editor tests that scan sources.
// The test setup (working directory = repo root, forks, shards, jacoco) is shared by the root build.gradle.kts.
plugins {
    alias(libs.plugins.kotlin.jvm)
    `java-test-fixtures`
}

repositories {
    mavenCentral()
}

dependencies {
    testFixturesApi(libs.junit.jupiter)
    testImplementation(libs.junit.jupiter)
}

kotlin {
    jvmToolchain(17)
}
