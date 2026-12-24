// The Skate online service (docs/online-service.md): Ktor 3 on Netty, plain JDBC to Postgres.
// Versions come from gradle/libs.versions.toml in this folder (the engine's catalog is out of reach of its Docker image).
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    application
    alias(libs.plugins.detekt)
}

group = "com.pafoid.skate.online"

repositories {
    mavenCentral()
}

dependencies {
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.netty)
    implementation(libs.ktor.server.status.pages)
    implementation(libs.ktor.server.call.logging)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.hikaricp)
    implementation(libs.postgresql)
    implementation(libs.logback.classic)

    testImplementation(kotlin("test"))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.ktor.server.test.host)
    // PostgresStore's SQL is kept portable and tested against H2 in PostgreSQL mode (no container needed)
    testImplementation(libs.h2)
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    detektPlugins(libs.detekt.formatting)
}

kotlin {
    jvmToolchain(17)
    compilerOptions.allWarningsAsErrors.set(true)
}

application {
    mainClass.set("com.pafoid.skate.online.MainKt")
    applicationName = "online"
    // Render's 512 MB instances (free and Starter): heap plus metaspace, threads and Netty's direct buffers fit
    applicationDefaultJvmArgs = listOf("-Xmx320m", "-XX:+ExitOnOutOfMemoryError")
}

val installDir = layout.buildDirectory.dir("install/online")

tasks.test {
    useJUnitPlatform()
    // Test results never come from the build cache (the engine build's rule): a result from another worktree may not hold
    outputs.cacheIf("test results are not shared between worktrees") { false }
    inputs.property("env.CI", providers.environmentVariable("CI").orElse(""))
    // DockerfileTest checks that the paths the Dockerfile copies and runs exist in the installDist output
    dependsOn(tasks.installDist)
    systemProperty("online.installDir", installDir.get().asFile.absolutePath)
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
