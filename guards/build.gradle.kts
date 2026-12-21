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
    testRuntimeOnly(platform("org.junit:junit-bom:${libs.versions.junit.get()}"))
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

kotlin {
    jvmToolchain(17)
}
