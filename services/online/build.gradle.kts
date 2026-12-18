// Versions match gradle/libs.versions.toml (kotlin, detekt, junit): this build cannot read the engine's catalog, since
// its Docker image holds only this folder. The service itself (Ktor, JDBC) and its application distribution come later.
plugins {
    kotlin("jvm") version "2.0.21"
    id("io.gitlab.arturbosch.detekt") version "1.23.8"
}

group = "com.pafoid.skate.online"

repositories {
    mavenCentral()
}

dependencies {
    testImplementation(kotlin("test"))
    testImplementation("org.junit.jupiter:junit-jupiter:5.10.0")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    detektPlugins("io.gitlab.arturbosch.detekt:detekt-formatting:1.23.8")
}

kotlin {
    jvmToolchain(17)
    compilerOptions.allWarningsAsErrors.set(true)
}

tasks.test {
    useJUnitPlatform()
    // Test results never come from the build cache (the engine build's rule): a result from another worktree may not hold
    outputs.cacheIf("test results are not shared between worktrees") { false }
}

// Lint: the engine's detekt rules (config/detekt/detekt.yml, two folders up) when this build runs inside the
// repository; the Docker build has no such file and never runs detekt.
val engineDetektConfig = file("../../config/detekt/detekt.yml")
detekt {
    buildUponDefaultConfig = true
    parallel = true
    if (engineDetektConfig.isFile) config.setFrom(engineDetektConfig)
    baseline = file("detekt-baseline.xml")
    source.setFrom("src/main/kotlin", "src/test/kotlin")
}
tasks.withType<io.gitlab.arturbosch.detekt.Detekt>().configureEach { jvmTarget = "17" }
tasks.withType<io.gitlab.arturbosch.detekt.DetektCreateBaselineTask>().configureEach { jvmTarget = "17" }
