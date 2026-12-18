// The Skate online service (docs/online-service.md): a standalone build, so its Docker image needs only this folder (no engine,
// assets or natives). The engine's settings.gradle includes it (includeBuild), which lets the herd builder and CI run
// its tests and lint: build.sh test|lint --module services:online, CI job `online`.
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "0.8.0"
}
// The included build's name: its tasks are :online:<task> from the engine's build
rootProject.name = "online"
