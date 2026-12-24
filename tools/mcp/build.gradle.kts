plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

application {
    mainClass.set("com.pafoid.skate.mcp.SkateMcpKt")
    applicationName = "skate-mcp"
}

tasks.named<JavaExec>("run") { workingDir = rootProject.projectDir }

tasks.jar {
    val libraries = configurations.runtimeClasspath.get()
    inputs.files(libraries).withPropertyName("launcherLibraries").withPathSensitivity(PathSensitivity.NAME_ONLY)
    manifest { attributes("Class-Path" to libraries.elements.map { jars -> jars.joinToString(" ") { it.asFile.name } }) }
}
tasks.startScripts { classpath = files(tasks.jar) }

repositories {
    mavenCentral()
}

dependencies {
    implementation(project(":"))
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.joml)

    testImplementation(kotlin("test"))
    testImplementation(libs.junit.jupiter)
}

tasks.test {
    useJUnitPlatform()
    workingDir = rootProject.projectDir
    maxHeapSize = "1G"
}

kotlin {
    jvmToolchain(17)
}
