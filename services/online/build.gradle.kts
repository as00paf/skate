// The Skate online service (docs/online-service.md): Ktor 3 on Netty, plain JDBC to Postgres.
// Versions match gradle/libs.versions.toml where both builds use a library (kotlin, kotlinx-serialization, detekt,
// junit): this build cannot read the engine's catalog, since its Docker image holds only this folder.
plugins {
    kotlin("jvm") version "2.0.21"
    kotlin("plugin.serialization") version "2.0.21"
    application
    id("io.gitlab.arturbosch.detekt") version "1.23.8"
}

group = "com.pafoid.skate.online"

repositories {
    mavenCentral()
}

val ktorVersion = "3.0.1"

dependencies {
    implementation("io.ktor:ktor-server-core:$ktorVersion")
    implementation("io.ktor:ktor-server-netty:$ktorVersion")
    implementation("io.ktor:ktor-server-status-pages:$ktorVersion")
    implementation("io.ktor:ktor-server-call-logging:$ktorVersion")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("com.zaxxer:HikariCP:5.1.0")
    implementation("org.postgresql:postgresql:42.7.4")
    implementation("ch.qos.logback:logback-classic:1.5.12")

    testImplementation(kotlin("test"))
    testImplementation("org.junit.jupiter:junit-jupiter:5.10.0")
    testImplementation("io.ktor:ktor-server-test-host:$ktorVersion")
    // PostgresStore's SQL is kept portable and tested against H2 in PostgreSQL mode (no container needed)
    testImplementation("com.h2database:h2:2.3.232")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    detektPlugins("io.gitlab.arturbosch.detekt:detekt-formatting:1.23.8")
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
